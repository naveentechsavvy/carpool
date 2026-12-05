package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.SeriesDtos;
import com.carpooling.entity.SavedRoute;
import com.carpooling.entity.Trip;
import com.carpooling.entity.TripSeries;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.TripMapper;
import com.carpooling.repository.SavedRouteMatchRepository;
import com.carpooling.repository.SavedRouteRepository;
import com.carpooling.repository.TripGeoRepository;
import com.carpooling.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Saved routes ("auto request"). A passenger saves a regular journey once; whenever a trip that fits
 * it is published (including each day of a repeat ride), a seat is requested automatically and the
 * passenger is told, or, with auto request off, the passenger just gets an alert. Saving a route
 * also checks trips already published for the next week.
 *
 * <p>Each pair (route, trip) is handled once, in its own small transactions, so a refused request
 * (full, blocked, women-only) never affects the others and is never retried.
 */
@Service
public class SavedRouteService {

    private static final Logger log = LoggerFactory.getLogger(SavedRouteService.class);
    private static final int MAX_ACTIVE_ROUTES = 6;
    private static final Duration LOOK_AHEAD = Duration.ofDays(8);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a");

    private final SavedRouteRepository routes;
    private final SavedRouteMatchRepository matcher;
    private final TripRepository trips;
    private final TripGeoRepository geo;
    private final BookingService bookings;
    private final WomenVerificationService women;
    private final NotificationService notifications;
    private final TransactionTemplate tx;
    private final int radiusM;

    public SavedRouteService(SavedRouteRepository routes, SavedRouteMatchRepository matcher, TripRepository trips,
                             TripGeoRepository geo, BookingService bookings, WomenVerificationService women,
                             NotificationService notifications, PlatformTransactionManager txManager,
                             AppProperties props) {
        this.routes = routes;
        this.matcher = matcher;
        this.trips = trips;
        this.geo = geo;
        this.bookings = bookings;
        this.women = women;
        this.notifications = notifications;
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.radiusM = props.search().defaultRadiusM();
    }

    // ------------------------------------------------------------------ passenger

    private static void checkWindow(LocalTime from, LocalTime until, String which) {
        if (!until.isAfter(from)) {
            throw ApiException.badRequest("INVALID_WINDOW", which + "the latest time must be after the earliest time");
        }
        if (Duration.between(from, until).compareTo(Duration.ofHours(3)) > 0) {
            throw ApiException.badRequest("WINDOW_TOO_LONG", which + "the time window can be at most 3 hours");
        }
    }

    public SeriesDtos.SavedRouteResponse create(UUID passengerId, SeriesDtos.CreateSavedRouteRequest req) {
        LocalTime from = TripSeriesService.parseTime(req.leaveFrom());
        LocalTime until = TripSeriesService.parseTime(req.leaveUntil());
        checkWindow(from, until, "");
        SeriesDtos.ReturnTrip back = req.returnTrip();
        LocalTime backFrom = back == null ? null : TripSeriesService.parseTime(back.leaveFrom());
        LocalTime backUntil = back == null ? null : TripSeriesService.parseTime(back.leaveUntil());
        if (back != null) {
            checkWindow(backFrom, backUntil, "Return trip: ");
        }
        boolean womenOnly = Boolean.TRUE.equals(req.womenOnly());
        if (womenOnly && !women.isVerifiedWoman(passengerId)) {
            throw ApiException.forbidden("Only verified women can ask for women-only rides");
        }
        if (geo.distanceMeters(req.origin().lat(), req.origin().lng(), req.destination().lat(), req.destination().lng()) < 500) {
            throw ApiException.badRequest("SAME_PLACE", "Pickup and destination are too close together");
        }
        ZoneId zone = TripSeriesService.zone(req.timezone());
        int needed = back == null ? 1 : 2;
        List<SavedRoute> saved = tx.execute(s -> {
            if (routes.countActive(passengerId) + needed > MAX_ACTIVE_ROUTES) {
                throw ApiException.conflict("TOO_MANY_ROUTES", "You can have " + MAX_ACTIVE_ROUTES
                        + " saved routes switched on (a commute with a return trip counts as 2). Turn one off first.");
            }
            UUID pair = back == null ? null : UUID.randomUUID();
            SavedRoute going = build(passengerId, req, req.origin(), req.destination(), from, until, zone, womenOnly, pair);
            if (back == null) {
                return List.of(going);
            }
            SavedRoute returning = build(passengerId, req, req.destination(), req.origin(), backFrom, backUntil, zone,
                    womenOnly, pair);
            return List.of(going, returning);
        });
        // Trips already published for the coming week count too (both directions).
        int handled = 0;
        for (SavedRoute r : saved) {
            List<SavedRouteMatchRepository.Pair> pairs = tx.execute(s ->
                    matcher.pairs(null, r.getId(), radiusM, Instant.now().plus(LOOK_AHEAD)));
            for (SavedRouteMatchRepository.Pair p : pairs) {
                handled += handle(p);
            }
        }
        return toResponse(saved.get(0), handled);
    }

    private SavedRoute build(UUID passengerId, SeriesDtos.CreateSavedRouteRequest req, CommonDtos.Location origin,
                             CommonDtos.Location destination, LocalTime from, LocalTime until, ZoneId zone,
                             boolean womenOnly, UUID pair) {
        SavedRoute r = new SavedRoute(passengerId);
        r.setOriginAddress(origin.address().trim());
        r.setOriginLat(origin.lat());
        r.setOriginLng(origin.lng());
        r.setDestinationAddress(destination.address().trim());
        r.setDestinationLat(destination.lat());
        r.setDestinationLng(destination.lng());
        r.setDaysMask(TripSeries.mask(req.days()));
        r.setLeaveFrom(from);
        r.setLeaveUntil(until);
        r.setTimezone(zone.getId());
        r.setSeats((short) req.seats());
        r.setWomenOnly(womenOnly);
        r.setAutoRequest(!Boolean.FALSE.equals(req.autoRequest()));
        r.setPairId(pair);
        r.setVehiclePref(req.vehiclePref() == null ? "ANY" : req.vehiclePref());
        return routes.saveAndFlush(r);
    }

    /** The route and, for a commute, its return trip. */
    private List<SavedRoute> withPartner(SavedRoute r) {
        return r.getPairId() == null ? List.of(r) : routes.findByPairId(r.getPairId());
    }

    public List<SeriesDtos.SavedRouteResponse> mine(UUID passengerId) {
        return tx.execute(s -> routes.findByPassengerIdOrderByCreatedAtDesc(passengerId).stream()
                .map(r -> toResponse(r, 0)).toList());
    }

    public SeriesDtos.SavedRouteResponse update(UUID passengerId, UUID routeId, SeriesDtos.UpdateSavedRouteRequest req) {
        return tx.execute(s -> {
            SavedRoute r = own(passengerId, routeId);
            // A commute's two directions are switched on/off together.
            List<SavedRoute> both = withPartner(r);
            if (req.active() != null) {
                long turningOn = both.stream().filter(x -> !x.isActive()).count();
                if (req.active() && turningOn > 0 && routes.countActive(passengerId) + turningOn > MAX_ACTIVE_ROUTES) {
                    throw ApiException.conflict("TOO_MANY_ROUTES",
                            "You already have " + MAX_ACTIVE_ROUTES + " saved routes switched on.");
                }
                both.forEach(x -> x.setActive(req.active()));
            }
            if (req.autoRequest() != null) {
                both.forEach(x -> x.setAutoRequest(req.autoRequest()));
            }
            return toResponse(r, 0);
        });
    }

    public void delete(UUID passengerId, UUID routeId) {
        tx.executeWithoutResult(s -> routes.deleteAll(withPartner(own(passengerId, routeId))));
    }

    // ------------------------------------------------------------------ matching

    /** A trip went live (a normal trip or a repeat-ride day): request seats for matching saved routes. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTripPublished(RideRequestService.TripPublishedEvent event) {
        try {
            List<SavedRouteMatchRepository.Pair> pairs = tx.execute(s ->
                    matcher.pairs(event.tripId(), null, radiusM, Instant.now().plus(LOOK_AHEAD)));
            for (SavedRouteMatchRepository.Pair p : pairs) {
                handle(p);
            }
        } catch (RuntimeException e) {
            log.warn("Saved-route matching failed for trip {}: {}", event.tripId(), e.getMessage());
        }
    }

    /** Returns 1 when a seat was requested or an alert was sent, 0 when skipped. */
    int handle(SavedRouteMatchRepository.Pair p) {
        Boolean claimed = tx.execute(s -> matcher.claim(p.routeId(), p.tripId(), "SKIPPED"));
        if (!Boolean.TRUE.equals(claimed)) {
            return 0;
        }
        SavedRoute r = tx.execute(s -> routes.findById(p.routeId()).orElse(null));
        Trip trip = tx.execute(s -> trips.findById(p.tripId()).orElse(null));
        if (r == null || trip == null) {
            return 0;
        }
        String when = WHEN.withZone(ZoneId.of(r.getTimezone())).format(p.estimatedPickupAt());
        Map<String, String> data = Map.of("tripId", trip.getId().toString(), "savedRouteId", r.getId().toString());

        if (!r.isAutoRequest()) {
            tx.executeWithoutResult(s -> {
                matcher.setOutcome(r.getId(), trip.getId(), "ALERTED", null);
                notifications.notify(r.getPassengerId(), NotificationService.RIDE_MATCH, "A ride on your saved route",
                        TripMapper.title(trip) + ", pickup around " + when + ". Open it to request a seat.", data);
            });
            return 1;
        }
        if (Boolean.TRUE.equals(tx.execute(s -> matcher.hasBookingAround(r.getPassengerId(), trip.getDepartureAt())))) {
            return 0; // already has a ride for that journey
        }
        try {
            BookingDtos.BookingResponse b = tx.execute(s -> bookings.request(r.getPassengerId(), trip.getId(),
                    new BookingDtos.BookingRequest(r.getSeats(),
                            new CommonDtos.Location(r.getOriginAddress(), r.getOriginLat(), r.getOriginLng()),
                            new CommonDtos.Location(r.getDestinationAddress(), r.getDestinationLat(), r.getDestinationLng()),
                            "Requested automatically from my saved route")));
            tx.executeWithoutResult(s -> {
                matcher.setOutcome(r.getId(), trip.getId(), "REQUESTED", b.id());
                notifications.notify(r.getPassengerId(), NotificationService.AUTO_REQUESTED, "Seat requested for you",
                        "We requested a seat on " + TripMapper.title(trip) + " (pickup around " + when
                                + ") from your saved route. You'll be told when the driver answers.",
                        Map.of("tripId", trip.getId().toString(), "bookingId", b.id().toString()));
            });
            return 1;
        } catch (ApiException e) {
            log.info("Auto request skipped for route {} on trip {}: {}", r.getId(), trip.getId(), e.getMessage());
            return 0;
        }
    }

    // ------------------------------------------------------------------ helpers

    private SavedRoute own(UUID passengerId, UUID routeId) {
        return routes.findById(routeId).filter(r -> r.getPassengerId().equals(passengerId))
                .orElseThrow(() -> ApiException.notFound("Saved route"));
    }

    private SeriesDtos.SavedRouteResponse toResponse(SavedRoute r, int matchesFoundNow) {
        Integer sent = tx.execute(s -> matcher.requestsSent(r.getId()));
        return new SeriesDtos.SavedRouteResponse(r.getId(),
                new CommonDtos.Location(r.getOriginAddress(), r.getOriginLat(), r.getOriginLng()),
                new CommonDtos.Location(r.getDestinationAddress(), r.getDestinationLat(), r.getDestinationLng()),
                TripSeries.days(r.getDaysMask()), r.getLeaveFrom().format(HM), r.getLeaveUntil().format(HM),
                r.getSeats(), r.isWomenOnly(), r.isAutoRequest(), r.isActive(), sent == null ? 0 : sent, matchesFoundNow,
                r.getPairId(), r.getVehiclePref());
    }
}
