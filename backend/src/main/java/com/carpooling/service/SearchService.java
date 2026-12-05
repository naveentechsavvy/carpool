package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.entity.Trip;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.TripMapper;
import com.carpooling.repository.TripGeoRepository;
import com.carpooling.repository.TripRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Passenger trip search and "nearby drivers", backed by PostGIS queries in {@link TripGeoRepository}. */
@Service
public class SearchService {

    public record SearchQuery(double pickupLat, double pickupLng, double dropLat, double dropLng, LocalDate date,
                              String timezone, int seats, Integer radiusM, boolean womenOnly, int page, int size,
                              String pickupAddress, String dropAddress, String vehicle, boolean helmet) {
        public SearchQuery(double pickupLat, double pickupLng, double dropLat, double dropLng, LocalDate date,
                           String timezone, int seats, Integer radiusM, boolean womenOnly, int page, int size,
                           String pickupAddress, String dropAddress) {
            this(pickupLat, pickupLng, dropLat, dropLng, date, timezone, seats, radiusM, womenOnly, page, size,
                    pickupAddress, dropAddress, null, false);
        }
    }

    private final TripGeoRepository geo;
    private final TripRepository trips;
    private final WomenVerificationService women;
    private final com.carpooling.integration.PlaceHints hints;
    private final TripMapper mapper;
    private final AppProperties.Search props;

    public SearchService(TripGeoRepository geo, TripRepository trips, WomenVerificationService women, TripMapper mapper,
                         AppProperties props, com.carpooling.integration.PlaceHints hints) {
        this.hints = hints;
        this.geo = geo;
        this.trips = trips;
        this.women = women;
        this.mapper = mapper;
        this.props = props.search();
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<TripDtos.TripMatchResponse> search(UUID viewerId, SearchQuery q) {
        int radius = radius(q.radiusM());
        ZoneId zone = zone(q.timezone());
        Instant now = Instant.now();
        Instant from;
        Instant to;
        if (q.date() == null) {
            from = now;
            to = now.plus(Duration.ofDays(30));
        } else {
            from = q.date().atStartOfDay(zone).toInstant();
            to = q.date().plusDays(1).atStartOfDay(zone).toInstant();
            if (to.isBefore(now)) {
                return CommonDtos.PageResponse.of(List.of(), q.page(), q.size(), 0);
            }
            if (from.isBefore(now)) {
                from = now;
            }
        }
        boolean female = women.isVerifiedWoman(viewerId);
        if (q.womenOnly() && !female) {
            throw ApiException.forbidden("Only verified women can use the women-only section");
        }
        // Rides that name the chosen places (start, stops, destination) match even if a bit off the route.
        String pickRx = hints.nameRegex(q.pickupAddress());
        String dropRx = hints.nameRegex(q.dropAddress());
        // "CAR" or "BIKE" narrows the results; anything else means all rides.
        String kind = "BIKE".equalsIgnoreCase(q.vehicle()) ? "BIKE" : "CAR".equalsIgnoreCase(q.vehicle()) ? "CAR" : "";
        long total = geo.countSearch(q.pickupLat(), q.pickupLng(), q.dropLat(), q.dropLng(), from, to, q.seats(), radius,
                viewerId, female, q.womenOnly(), pickRx, dropRx, kind, q.helmet());
        List<TripGeoRepository.Match> matches = geo.search(q.pickupLat(), q.pickupLng(), q.dropLat(), q.dropLng(), from,
                to, q.seats(), radius, viewerId, female, q.womenOnly(), pickRx, dropRx, q.size(), q.page() * q.size(), kind, q.helmet());

        Map<UUID, Trip> byId = trips.findAllById(matches.stream().map(TripGeoRepository.Match::tripId).toList())
                .stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
        List<Trip> ordered = matches.stream().map(m -> byId.get(m.tripId())).toList();
        List<TripDtos.TripResponse> responses = mapper.toResponses(ordered, viewerId);

        List<TripDtos.TripMatchResponse> items = new java.util.ArrayList<>();
        for (int i = 0; i < matches.size(); i++) {
            TripGeoRepository.Match m = matches.get(i);
            Trip t = ordered.get(i);
            double fraction = Math.max(0, m.dropoffFraction() - m.pickupFraction());
            Integer segDistance = t.getRouteDistanceM() == null ? null : (int) Math.round(t.getRouteDistanceM() * fraction);
            Integer segDuration = t.getRouteDurationS() == null ? null : (int) Math.round(t.getRouteDurationS() * fraction);
            items.add(new TripDtos.TripMatchResponse(responses.get(i), round(m.pickupDistanceM()),
                    round(m.dropoffDistanceM()), segDistance, segDuration));
        }
        return CommonDtos.PageResponse.of(items, q.page(), q.size(), total);
    }

    @Transactional(readOnly = true)
    public List<TripDtos.NearbyTripResponse> nearby(UUID viewerId, double lat, double lng, Integer radiusM, int hours,
                                                   boolean womenOnly) {
        int radius = radius(radiusM);
        int window = Math.max(1, Math.min(hours, 72));
        boolean female = women.isVerifiedWoman(viewerId);
        if (womenOnly && !female) {
            throw ApiException.forbidden("Only verified women can use the women-only section");
        }
        Instant now = Instant.now();
        List<TripGeoRepository.Nearby> rows = geo.nearby(lat, lng, radius, now, now.plus(Duration.ofHours(window)),
                viewerId, female, womenOnly, 30);
        Map<UUID, Trip> byId = trips.findAllById(rows.stream().map(TripGeoRepository.Nearby::tripId).toList())
                .stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
        List<Trip> ordered = rows.stream().map(r -> byId.get(r.tripId())).toList();
        List<TripDtos.TripResponse> responses = mapper.toResponses(ordered, viewerId);
        Map<UUID, Double> distance = new HashMap<>();
        rows.forEach(r -> distance.put(r.tripId(), r.distanceM()));
        return responses.stream().map(r -> new TripDtos.NearbyTripResponse(r, round(distance.get(r.id())))).toList();
    }

    private int radius(Integer requested) {
        int r = requested == null ? props.defaultRadiusM() : requested;
        if (r < 100 || r > props.maxRadiusM()) {
            throw ApiException.badRequest("INVALID_RADIUS", "Radius must be between 100 and " + props.maxRadiusM() + " metres");
        }
        return r;
    }

    private static ZoneId zone(String tz) {
        try {
            return ZoneId.of(tz == null || tz.isBlank() ? "Asia/Kolkata" : tz);
        } catch (DateTimeException e) {
            throw ApiException.badRequest("INVALID_TIMEZONE", "Unknown timezone");
        }
    }

    private static double round(double metres) {
        return Math.round(metres * 10) / 10.0;
    }
}
