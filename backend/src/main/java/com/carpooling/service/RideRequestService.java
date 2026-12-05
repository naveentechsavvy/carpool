package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.RideRequestDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.RideRequest;
import com.carpooling.entity.Trip;
import com.carpooling.entity.TripInvite;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.TripMapper;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.RideMatchRepository;
import com.carpooling.repository.RideRequestRepository;
import com.carpooling.repository.TripGeoRepository;
import com.carpooling.repository.TripInviteRepository;
import com.carpooling.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Two-way matching. Passengers post what they need; drivers see matching passengers on their
 * route and invite them; accepting an invite books the seat. Passengers are alerted when a new
 * trip matching their request is published.
 */
@Service
public class RideRequestService {

    private static final Logger log = LoggerFactory.getLogger(RideRequestService.class);
    static final Duration MAX_WINDOW = Duration.ofHours(3);
    private static final int MAX_OPEN_PER_PASSENGER = 5;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("d MMM, h:mm a").withZone(ZoneId.of("Asia/Kolkata"));

    private final RideRequestRepository requests;
    private final TripInviteRepository invites;
    private final RideMatchRepository matcher;
    private final TripRepository trips;
    private final TripGeoRepository geo;
    private final TripMapper tripMapper;
    private final UserMapper userMapper;
    private final BookingService bookings;
    private final WomenVerificationService women;
    private final NotificationService notifications;
    private final int radiusM;

    public RideRequestService(RideRequestRepository requests, TripInviteRepository invites, RideMatchRepository matcher,
                              TripRepository trips, TripGeoRepository geo, TripMapper tripMapper,
                              UserMapper userMapper, BookingService bookings, WomenVerificationService women,
                              NotificationService notifications, AppProperties props) {
        this.requests = requests;
        this.invites = invites;
        this.matcher = matcher;
        this.trips = trips;
        this.geo = geo;
        this.tripMapper = tripMapper;
        this.userMapper = userMapper;
        this.bookings = bookings;
        this.women = women;
        this.notifications = notifications;
        this.radiusM = props.search().defaultRadiusM();
    }

    // ------------------------------------------------------------------ passenger

    @Transactional
    public RideRequestDtos.RideRequestResponse create(UUID passengerId, RideRequestDtos.CreateRideRequest req) {
        Instant now = Instant.now();
        Instant from = req.earliestDeparture();
        Instant to = req.latestDeparture();
        if (!to.isAfter(from)) {
            throw ApiException.badRequest("INVALID_WINDOW", "The latest time must be after the earliest time");
        }
        if (Duration.between(from, to).compareTo(MAX_WINDOW) > 0) {
            throw ApiException.badRequest("WINDOW_TOO_LONG", "The time window can be at most 3 hours");
        }
        if (!to.isAfter(now.plus(Duration.ofMinutes(10)))) {
            throw ApiException.badRequest("WINDOW_IN_PAST", "Choose a time in the future");
        }
        if (from.isAfter(now.plus(Duration.ofDays(30)))) {
            throw ApiException.badRequest("TOO_FAR_AHEAD", "You can post up to 30 days ahead");
        }
        boolean womenOnly = Boolean.TRUE.equals(req.womenOnly());
        if (womenOnly && !women.isVerifiedWoman(passengerId)) {
            throw ApiException.forbidden("Only verified women can ask for women-only rides");
        }
        if (geo.distanceMeters(req.origin().lat(), req.origin().lng(), req.destination().lat(),
                req.destination().lng()) < 500) {
            throw ApiException.badRequest("SAME_PLACE", "Pickup and destination are too close together");
        }
        if (requests.countOpen(passengerId, now) >= MAX_OPEN_PER_PASSENGER) {
            throw ApiException.conflict("TOO_MANY_REQUESTS",
                    "You already have " + MAX_OPEN_PER_PASSENGER + " open ride requests. Cancel one first.");
        }
        RideRequest r = new RideRequest(passengerId);
        r.setOriginAddress(req.origin().address().trim());
        r.setOriginLat(req.origin().lat());
        r.setOriginLng(req.origin().lng());
        r.setDestinationAddress(req.destination().address().trim());
        r.setDestinationLat(req.destination().lat());
        r.setDestinationLng(req.destination().lng());
        r.setEarliestDeparture(from.isBefore(now) ? now : from);
        r.setLatestDeparture(to);
        r.setSeats((short) req.seats());
        r.setWomenOnly(womenOnly);
        r.setNote(AuthService.blankToNull(req.note()));
        r = requests.saveAndFlush(r);
        return toResponse(r, List.of());
    }

    @Transactional(readOnly = true)
    public List<RideRequestDtos.RideRequestResponse> mine(UUID passengerId) {
        List<RideRequest> list = requests.findTop50ByPassengerIdOrderByCreatedAtDesc(passengerId);
        Map<UUID, List<TripInvite>> byRequest = invites.findByRideRequestIdInOrderByCreatedAtDesc(
                        list.stream().map(RideRequest::getId).toList())
                .stream().collect(Collectors.groupingBy(TripInvite::getRideRequestId));
        return list.stream().map(r -> toResponse(r, byRequest.getOrDefault(r.getId(), List.of()))).toList();
    }

    @Transactional
    public void cancel(UUID passengerId, UUID requestId) {
        RideRequest r = ownRequest(passengerId, requestId);
        if (r.getStatus() != RideRequest.Status.ACTIVE) {
            throw ApiException.conflict("NOT_ACTIVE", "This request is already " + r.getStatus().name().toLowerCase());
        }
        r.setStatus(RideRequest.Status.CANCELLED);
        for (TripInvite i : invites.findByRideRequestIdAndStatus(requestId, TripInvite.Status.PENDING)) {
            i.setStatus(TripInvite.Status.CANCELLED);
            i.setRespondedAt(Instant.now());
        }
    }

    /** Published trips that fit this request right now, best first. */
    @Transactional(readOnly = true)
    public List<TripDtos.TripMatchResponse> matchingTrips(UUID passengerId, UUID requestId) {
        ownRequest(passengerId, requestId);
        List<RideMatchRepository.Pair> pairs = matcher.pairs(null, requestId, radiusM);
        Map<UUID, Trip> byId = trips.findAllById(pairs.stream().map(RideMatchRepository.Pair::tripId).toList())
                .stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
        List<Trip> ordered = pairs.stream().map(p -> byId.get(p.tripId())).toList();
        List<TripDtos.TripResponse> responses = tripMapper.toResponses(ordered, passengerId);
        List<TripDtos.TripMatchResponse> out = new java.util.ArrayList<>();
        for (int i = 0; i < pairs.size(); i++) {
            RideMatchRepository.Pair p = pairs.get(i);
            Trip t = ordered.get(i);
            double f = Math.max(0, p.dropoffFraction() - p.pickupFraction());
            out.add(new TripDtos.TripMatchResponse(responses.get(i), round(p.pickupDistanceM()),
                    round(p.dropoffDistanceM()),
                    t.getRouteDistanceM() == null ? null : (int) Math.round(t.getRouteDistanceM() * f),
                    t.getRouteDurationS() == null ? null : (int) Math.round(t.getRouteDurationS() * f)));
        }
        return out;
    }

    @Transactional
    public RideRequestDtos.AcceptInviteResponse acceptInvite(UUID passengerId, UUID inviteId) {
        TripInvite invite = pendingInvite(passengerId, inviteId);
        RideRequest r = requests.findByIdForUpdate(invite.getRideRequestId())
                .orElseThrow(() -> ApiException.notFound("Ride request"));
        if (!r.isOpen(Instant.now())) {
            throw ApiException.conflict("NOT_ACTIVE", "This ride request is no longer open");
        }
        Booking b = bookings.bookFromInvite(passengerId, invite.getTripId(), new BookingDtos.BookingRequest(
                r.getSeats(),
                new CommonDtos.Location(r.getOriginAddress(), r.getOriginLat(), r.getOriginLng()),
                new CommonDtos.Location(r.getDestinationAddress(), r.getDestinationLat(), r.getDestinationLng()),
                r.getNote()));
        // The seat reservation clears the persistence context; work on fresh (still locked) rows.
        invite = invites.findById(inviteId).orElseThrow();
        r = requests.findById(r.getId()).orElseThrow();
        Instant now = Instant.now();
        invite.setStatus(TripInvite.Status.ACCEPTED);
        invite.setRespondedAt(now);
        invite.setBookingId(b.getId());
        r.setStatus(RideRequest.Status.MATCHED);
        r.setBookingId(b.getId());
        // She has a ride now: other drivers' invites for this request are withdrawn.
        for (TripInvite other : invites.findByRideRequestIdAndStatus(r.getId(), TripInvite.Status.PENDING)) {
            if (!other.getId().equals(inviteId)) {
                other.setStatus(TripInvite.Status.CANCELLED);
                other.setRespondedAt(now);
            }
        }
        Trip trip = trips.findById(invite.getTripId()).orElseThrow();
        notifications.notify(invite.getDriverId(), NotificationService.INVITE_ACCEPTED, "Invite accepted",
                firstName(passengerId) + " accepted your invite. Their seat on " + TripMapper.title(trip)
                        + " is confirmed.",
                Map.of("tripId", trip.getId().toString(), "bookingId", b.getId().toString()));
        return new RideRequestDtos.AcceptInviteResponse(b.getId(), trip.getId());
    }

    @Transactional
    public void declineInvite(UUID passengerId, UUID inviteId) {
        TripInvite invite = pendingInvite(passengerId, inviteId);
        invite.setStatus(TripInvite.Status.DECLINED);
        invite.setRespondedAt(Instant.now());
        notifications.notify(invite.getDriverId(), NotificationService.INVITE_DECLINED, "Invite declined",
                firstName(passengerId) + " can't join this ride.",
                Map.of("tripId", invite.getTripId().toString()));
    }

    // ------------------------------------------------------------------ driver

    /** Passengers whose open request fits this trip (the driver's own trip only). */
    @Transactional(readOnly = true)
    public List<RideRequestDtos.RequestMatchResponse> matchingPassengers(UUID driverId, UUID tripId) {
        Trip trip = ownTrip(driverId, tripId);
        List<RideMatchRepository.Pair> pairs = matcher.pairs(trip.getId(), null, radiusM);
        Map<UUID, RideRequest> byId = requests.findAllById(pairs.stream().map(RideMatchRepository.Pair::requestId).toList())
                .stream().collect(Collectors.toMap(RideRequest::getId, Function.identity()));
        Map<UUID, String> invited = new HashMap<>();
        invites.findByTripId(tripId).forEach(i -> invited.put(i.getRideRequestId(), i.getStatus().name()));
        Map<UUID, CommonDtos.UserSummary> people = userMapper.summaries(
                byId.values().stream().map(RideRequest::getPassengerId).toList());
        return pairs.stream().map(p -> {
            RideRequest r = byId.get(p.requestId());
            return new RideRequestDtos.RequestMatchResponse(r.getId(), firstNameOnly(people.get(r.getPassengerId())),
                    area(r.getOriginAddress()), area(r.getDestinationAddress()), round(p.pickupDistanceM()),
                    round(p.dropoffDistanceM()), r.getEarliestDeparture(), r.getLatestDeparture(),
                    p.estimatedPickupAt(), r.getSeats(), r.getNote(), invited.get(r.getId()));
        }).toList();
    }

    @Transactional
    public void invite(UUID driverId, UUID tripId, RideRequestDtos.InviteRequest req) {
        Trip trip = ownTrip(driverId, tripId);
        if (matcher.pairs(tripId, req.rideRequestId(), radiusM).isEmpty()) {
            throw ApiException.conflict("NO_LONGER_MATCHES",
                    "This passenger no longer fits this ride (time, route, seats or availability changed)");
        }
        RideRequest r = requests.findById(req.rideRequestId()).orElseThrow(() -> ApiException.notFound("Ride request"));
        TripInvite invite = new TripInvite(tripId, r.getId(), driverId, r.getPassengerId());
        invite.setMessage(AuthService.blankToNull(req.message()));
        try {
            invite = invites.saveAndFlush(invite);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("ALREADY_INVITED", "You already invited this passenger to this ride");
        }
        notifications.notify(r.getPassengerId(), NotificationService.RIDE_INVITE, "A driver can take you",
                firstName(driverId) + " is going your way (" + TripMapper.title(trip) + ", leaves "
                        + TIME.format(trip.getDepartureAt()) + ", ₹" + trip.getPricePerSeat().stripTrailingZeros()
                        .toPlainString() + "/seat). Tap to accept or decline.",
                Map.of("inviteId", invite.getId().toString(), "rideRequestId", r.getId().toString(),
                        "tripId", tripId.toString()));
    }

    // ------------------------------------------------------------------ alerts

    /** Published by TripService when a trip goes live. */
    public record TripPublishedEvent(UUID tripId) {
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onTripPublished(TripPublishedEvent event) {
        alertMatchingPassengers(event.tripId());
    }

    /**
     * Called after a trip is published: tells passengers with a matching open request. Failures are
     * logged and never block publishing.
     */
    public void alertMatchingPassengers(UUID tripId) {
        try {
            List<RideMatchRepository.Pair> pairs = matcher.pairs(tripId, null, radiusM);
            if (pairs.isEmpty()) {
                return;
            }
            Trip trip = trips.findById(tripId).orElseThrow();
            Map<UUID, RideRequest> byId = requests.findAllById(pairs.stream().map(RideMatchRepository.Pair::requestId).toList())
                    .stream().collect(Collectors.toMap(RideRequest::getId, Function.identity()));
            Set<UUID> told = new HashSet<>();
            for (RideMatchRepository.Pair p : pairs) {
                RideRequest r = byId.get(p.requestId());
                if (r == null || !told.add(r.getPassengerId())) {
                    continue;
                }
                notifications.notify(r.getPassengerId(), NotificationService.RIDE_MATCH, "A ride matches your request",
                        TripMapper.title(trip) + ", pickup around " + TIME.format(p.estimatedPickupAt())
                                + ". Open it to request a seat.",
                        Map.of("tripId", tripId.toString(), "rideRequestId", r.getId().toString()));
            }
        } catch (RuntimeException e) {
            log.warn("Could not send ride-match alerts for trip {}: {}", tripId, e.getMessage());
        }
    }

    // ------------------------------------------------------------------ helpers

    private RideRequestDtos.RideRequestResponse toResponse(RideRequest r, List<TripInvite> list) {
        Instant now = Instant.now();
        String status = r.getStatus() == RideRequest.Status.ACTIVE && !r.getLatestDeparture().isAfter(now)
                ? "EXPIRED" : r.getStatus().name();
        int matching = r.isOpen(now) ? matcher.pairs(null, r.getId(), radiusM).size() : 0;
        Map<UUID, TripDtos.TripResponse> tripsById = new HashMap<>();
        if (!list.isEmpty()) {
            List<Trip> tripList = trips.findAllById(list.stream().map(TripInvite::getTripId).distinct().toList());
            List<TripDtos.TripResponse> mapped = tripMapper.toResponses(tripList, r.getPassengerId());
            mapped.forEach(t -> tripsById.put(t.id(), t));
        }
        List<RideRequestDtos.InviteResponse> inv = list.stream().map(i -> {
            TripDtos.TripResponse t = tripsById.get(i.getTripId());
            // An unanswered invite for a trip that already left or was cancelled is shown as expired.
            String s = i.getStatus() == TripInvite.Status.PENDING && t != null
                    && (t.status() != Trip.Status.PUBLISHED || !t.departureAt().isAfter(now))
                    ? "EXPIRED" : i.getStatus().name();
            return new RideRequestDtos.InviteResponse(i.getId(), i.getRideRequestId(), s, i.getMessage(),
                    i.getBookingId(), i.getCreatedAt(), t);
        }).toList();
        return new RideRequestDtos.RideRequestResponse(r.getId(),
                new CommonDtos.Location(r.getOriginAddress(), r.getOriginLat(), r.getOriginLng()),
                new CommonDtos.Location(r.getDestinationAddress(), r.getDestinationLat(), r.getDestinationLng()),
                r.getEarliestDeparture(), r.getLatestDeparture(), r.getSeats(), r.isWomenOnly(), r.getNote(), status,
                r.getBookingId(), r.getCreatedAt(), matching, inv);
    }

    private TripInvite pendingInvite(UUID passengerId, UUID inviteId) {
        TripInvite invite = invites.findByIdForUpdate(inviteId).orElseThrow(() -> ApiException.notFound("Invite"));
        if (!invite.getPassengerId().equals(passengerId)) {
            throw ApiException.notFound("Invite");
        }
        if (invite.getStatus() != TripInvite.Status.PENDING) {
            throw ApiException.conflict("INVITE_NOT_PENDING", "This invite is already " + invite.getStatus().name().toLowerCase());
        }
        return invite;
    }

    private RideRequest ownRequest(UUID passengerId, UUID requestId) {
        RideRequest r = requests.findById(requestId).orElseThrow(() -> ApiException.notFound("Ride request"));
        if (!r.getPassengerId().equals(passengerId)) {
            throw ApiException.notFound("Ride request");
        }
        return r;
    }

    private Trip ownTrip(UUID driverId, UUID tripId) {
        Trip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!t.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Trip");
        }
        if (t.getStatus() != Trip.Status.PUBLISHED || !t.getDepartureAt().isAfter(Instant.now())) {
            throw ApiException.conflict("TRIP_NOT_BOOKABLE", "Only upcoming published trips can take passengers");
        }
        return t;
    }

    private String firstName(UUID userId) {
        CommonDtos.UserSummary s = userMapper.summary(userId);
        return s == null ? "Someone" : s.fullName().trim().split("\\s+")[0];
    }

    /** Privacy: drivers see only the first name of a passenger they have not been matched with yet. */
    private static CommonDtos.UserSummary firstNameOnly(CommonDtos.UserSummary s) {
        if (s == null) {
            return null;
        }
        return new CommonDtos.UserSummary(s.id(), s.fullName().trim().split("\\s+")[0], s.photoUrl(), s.ratingAvg(),
                s.ratingCount(), s.verifiedDriver());
    }

    /**
     * Approximate area from a full address ("12, 5th Cross, Koramangala, Bengaluru, Karnataka, India"
     * gives "Koramangala, Bengaluru"): the house/street part is dropped.
     */
    static String area(String address) {
        // Drop house numbers, numbered streets, PIN codes and the country.
        List<String> p = java.util.Arrays.stream(address.split(",")).map(String::trim)
                .filter(s -> !s.isEmpty() && !Character.isDigit(s.charAt(0)) && !s.equalsIgnoreCase("India"))
                .toList();
        if (p.isEmpty()) {
            return "Nearby";
        }
        if (p.size() >= 4) {
            // "Koramangala 5th Block, Koramangala, Bengaluru, Karnataka": skip the most precise part.
            return p.get(1) + ", " + p.get(2);
        }
        return p.size() == 1 ? p.get(0) : p.get(0) + ", " + p.get(1);
    }

    private static double round(double m) {
        return Math.round(m * 10) / 10.0;
    }
}
