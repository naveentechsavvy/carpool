package com.carpooling.service;

import com.carpooling.dto.SeriesDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Trip;
import com.carpooling.entity.TripSeries;
import com.carpooling.exception.ApiException;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.TripSeriesRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * Repeat rides. A driver offers "Mon-Fri 8:00 AM" once; each day's trip is created (and published)
 * about a week ahead, so passengers can find and book it like any other trip. Each day goes through
 * the normal trip checks (verified driver, vehicle, seats) and triggers the normal alerts.
 */
@Service
public class TripSeriesService {

    private static final Logger log = LoggerFactory.getLogger(TripSeriesService.class);
    /** How far ahead each day's trip is created. */
    static final int DAYS_AHEAD = 7;
    private static final Duration MIN_LEAD = Duration.ofMinutes(30);
    private static final List<Trip.Status> OPEN = List.of(Trip.Status.DRAFT, Trip.Status.PUBLISHED);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final TripSeriesRepository series;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final TripService tripService;
    private final JsonMapper json;

    public TripSeriesService(TripSeriesRepository series, TripRepository trips, BookingRepository bookings,
                             TripService tripService, JsonMapper json) {
        this.series = series;
        this.trips = trips;
        this.bookings = bookings;
        this.tripService = tripService;
        this.json = json;
    }

    public SeriesDtos.SeriesResponse create(UUID driverId, SeriesDtos.CreateSeriesRequest req) {
        ZoneId zone = zone(req.timezone());
        ZonedDateTime first = req.trip().departureAt().atZone(zone);
        TripSeries s = new TripSeries(driverId);
        s.setTimezone(zone.getId());
        s.setDepartureTime(first.toLocalTime().withSecond(0).withNano(0));
        s.setDaysMask(TripSeries.mask(req.days()));
        s.setStartDate(first.toLocalDate());
        s.setEndDate(first.toLocalDate().plusWeeks(req.weeks()).minusDays(1));
        TripDtos.CreateTripRequest t = req.trip();
        s.setTemplate(json.writeValueAsString(new TripDtos.CreateTripRequest(t.vehicleId(), t.origin(), t.destination(),
                t.stops(), t.departureAt(), t.seats(), t.pricePerSeat(), t.description(), t.preferences(), true)));
        s = series.saveAndFlush(s);

        Generation g = generate(s, Instant.now());
        if (g.created == 0) {
            // Nothing could be created (for example the driver isn't verified yet): don't keep an empty series.
            series.delete(s);
            if (g.lastError != null) {
                throw g.lastError;
            }
            throw ApiException.badRequest("NO_DAYS", "None of the chosen days falls within the next week. Check the days and start date.");
        }
        return toResponse(s, g.created);
    }

    public List<SeriesDtos.SeriesResponse> mine(UUID driverId) {
        return series.findByDriverIdOrderByCreatedAtDesc(driverId).stream().map(s -> toResponse(s, 0)).toList();
    }

    /** Stops creating new days; optionally cancels upcoming days that nobody has booked. */
    public SeriesDtos.SeriesResponse stop(UUID driverId, UUID seriesId, boolean cancelUnbooked) {
        TripSeries s = series.findById(seriesId).filter(x -> x.getDriverId().equals(driverId))
                .orElseThrow(() -> ApiException.notFound("Repeat ride"));
        s.setActive(false);
        series.save(s);
        if (cancelUnbooked) {
            for (Trip t : trips.findBySeriesIdAndStatusInAndDepartureAtAfterOrderByDepartureAtAsc(seriesId, OPEN, Instant.now())) {
                if (!bookings.existsByTripIdAndStatusIn(t.getId(), List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED))) {
                    tripService.cancel(driverId, t.getId(), "The driver stopped this repeat ride");
                }
            }
        }
        return toResponse(s, 0);
    }

    /** Keeps every active series stocked a week ahead. Runs every hour. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 120_000)
    public void generateDue() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        for (TripSeries s : series.finished(today)) {
            s.setActive(false);
            series.save(s);
        }
        for (TripSeries s : series.needingGeneration(today, today.plusDays(DAYS_AHEAD - 1))) {
            try {
                generate(s, Instant.now());
            } catch (RuntimeException e) {
                log.warn("Repeat ride {} could not create its days: {}", s.getId(), e.getMessage());
            }
        }
    }

    record Generation(int created, ApiException lastError) {
    }

    /** Creates the missing days from the last generated day up to a week ahead. */
    Generation generate(TripSeries s, Instant now) {
        ZoneId zone = ZoneId.of(s.getTimezone());
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate from = s.getGeneratedUntil() == null ? s.getStartDate() : s.getGeneratedUntil().plusDays(1);
        if (from.isBefore(today)) {
            from = today;
        }
        LocalDate until = today.plusDays(DAYS_AHEAD - 1);
        if (until.isAfter(s.getEndDate())) {
            until = s.getEndDate();
        }
        TripDtos.CreateTripRequest template = json.readValue(s.getTemplate(), TripDtos.CreateTripRequest.class);
        int created = 0;
        ApiException lastError = null;
        for (LocalDate d = from; !d.isAfter(until); d = d.plusDays(1)) {
            if (!s.runsOn(d.getDayOfWeek())) {
                continue;
            }
            Instant departure = ZonedDateTime.of(d, s.getDepartureTime(), zone).toInstant();
            if (departure.isBefore(now.plus(MIN_LEAD))) {
                continue;
            }
            try {
                tripService.create(s.getDriverId(), withDeparture(template, departure), s.getId());
                created++;
            } catch (DataIntegrityViolationException e) {
                // That day already exists (generation ran twice): fine.
            } catch (ApiException e) {
                lastError = e;
                log.info("Repeat ride {} skipped {}: {}", s.getId(), d, e.getMessage());
            }
        }
        if (!until.isBefore(from)) {
            s.setGeneratedUntil(until);
            series.save(s);
        }
        return new Generation(created, lastError);
    }

    private static TripDtos.CreateTripRequest withDeparture(TripDtos.CreateTripRequest t, Instant departure) {
        return new TripDtos.CreateTripRequest(t.vehicleId(), t.origin(), t.destination(), t.stops(), departure, t.seats(),
                t.pricePerSeat(), t.description(), t.preferences(), true);
    }

    private SeriesDtos.SeriesResponse toResponse(TripSeries s, int createdNow) {
        TripDtos.CreateTripRequest t = json.readValue(s.getTemplate(), TripDtos.CreateTripRequest.class);
        int upcoming = trips.findBySeriesIdAndStatusInAndDepartureAtAfterOrderByDepartureAtAsc(s.getId(),
                List.of(Trip.Status.PUBLISHED, Trip.Status.IN_PROGRESS), Instant.now()).size();
        return new SeriesDtos.SeriesResponse(s.getId(), t.origin(), t.destination(), TripSeries.days(s.getDaysMask()),
                s.getDepartureTime().format(HM), s.getStartDate(), s.getEndDate(), s.isActive(), t.seats(),
                t.pricePerSeat(), upcoming, createdNow);
    }

    static ZoneId zone(String tz) {
        try {
            return ZoneId.of(tz == null || tz.isBlank() ? "Asia/Kolkata" : tz);
        } catch (DateTimeException e) {
            throw ApiException.badRequest("INVALID_TIMEZONE", "Unknown timezone");
        }
    }

    static LocalTime parseTime(String hhmm) {
        try {
            return LocalTime.parse(hhmm, HM);
        } catch (RuntimeException e) {
            throw ApiException.badRequest("INVALID_TIME", "Times must look like 08:30");
        }
    }
}
