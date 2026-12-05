package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Trip;
import com.carpooling.entity.UserProfile;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.BookingMapper;
import com.carpooling.mapper.TripMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.ReviewRepository;
import com.carpooling.repository.TripGeoRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserBlockRepository;
import com.carpooling.repository.UserProfileRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Booking workflow: request -> (driver) accept / reject -> completed with the trip, or cancelled.
 *
 * <p>Overbooking is prevented in the database: seats are taken with one conditional UPDATE
 * ({@code seats_available >= n}) when the driver accepts, the booking row is locked while it changes
 * state, and a CHECK constraint keeps seats_available from going below zero. A partial unique index
 * stops a passenger from holding two active requests for the same trip.
 */
@Service
public class BookingService {

    private static final java.security.SecureRandom PICKUP_CODES = new java.security.SecureRandom();

    private static final List<Booking.Status> ACTIVE = List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED);
    private static final Instant FAR_PAST = Instant.parse("2000-01-01T00:00:00Z");
    private static final Instant FAR_FUTURE = Instant.parse("2100-01-01T00:00:00Z");

    private final BookingRepository bookings;
    private final TripRepository trips;
    private final TripGeoRepository geo;
    private final UserProfileRepository profiles;
    private final UserBlockRepository blocks;
    private final ReviewRepository reviews;
    private final PaymentService payments;
    private final NotificationService notifications;
    private final BookingMapper bookingMapper;
    private final TripMapper tripMapper;
    private final WomenVerificationService women;
    private final AppProperties props;

    public BookingService(BookingRepository bookings, TripRepository trips, TripGeoRepository geo,
                          UserProfileRepository profiles, UserBlockRepository blocks, ReviewRepository reviews,
                          PaymentService payments, NotificationService notifications, BookingMapper bookingMapper,
                          TripMapper tripMapper, WomenVerificationService women, AppProperties props) {
        this.women = women;
        this.bookings = bookings;
        this.trips = trips;
        this.geo = geo;
        this.profiles = profiles;
        this.blocks = blocks;
        this.reviews = reviews;
        this.payments = payments;
        this.notifications = notifications;
        this.bookingMapper = bookingMapper;
        this.tripMapper = tripMapper;
        this.props = props;
    }

    @Transactional
    public BookingDtos.BookingResponse request(UUID passengerId, UUID tripId, BookingDtos.BookingRequest req) {
        Trip trip = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        Booking b = createPending(passengerId, trip, req);
        String name = name(passengerId);
        notifications.notify(trip.getDriverId(), NotificationService.BOOKING_REQUESTED, "New seat request",
                name + " requested " + seatsText(b.getSeats()) + " on " + TripMapper.title(trip) + ".",
                Map.of("tripId", tripId.toString(), "bookingId", b.getId().toString()));
        return bookingMapper.toResponse(b, trip.getDriverId());
    }

    /**
     * A passenger accepted a driver's invite: the booking is created already confirmed, with the same
     * checks as a normal request and the same atomic seat reservation as an accept. No booking
     * notifications here; the caller tells the driver that the invite was accepted.
     */
    @Transactional
    public Booking bookFromInvite(UUID passengerId, UUID tripId, BookingDtos.BookingRequest req) {
        Trip trip = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        Booking b = createPending(passengerId, trip, req);
        b.setStatus(Booking.Status.ACCEPTED);
        b.setDecidedAt(Instant.now());
        if (trips.reserveSeats(trip.getId(), b.getSeats()) == 0) {
            throw ApiException.conflict("NOT_ENOUGH_SEATS", "Sorry, this ride no longer has enough free seats");
        }
        return b;
    }

    private Booking createPending(UUID passengerId, Trip trip, BookingDtos.BookingRequest req) {
        UUID tripId = trip.getId();
        if (trip.getDriverId().equals(passengerId)) {
            throw ApiException.badRequest("OWN_TRIP", "You can't book your own trip");
        }
        if (blocks.blockedEitherWay(passengerId, trip.getDriverId())) {
            throw ApiException.notFound("Trip");
        }
        if (trip.getStatus() != Trip.Status.PUBLISHED || !trip.getDepartureAt().isAfter(Instant.now())) {
            throw ApiException.conflict("TRIP_NOT_BOOKABLE", "This trip is no longer accepting bookings");
        }
        if (trip.isWomenOnly() && !women.isVerifiedWoman(passengerId)) {
            throw ApiException.forbidden("This is a women-only ride. Only verified women can book it.");
        }
        if (req.seats() > trip.getSeatsAvailable()) {
            throw ApiException.conflict("NOT_ENOUGH_SEATS", "Only " + trip.getSeatsAvailable() + " seat(s) left");
        }
        CommonDtos.Location pickup = req.pickup() != null ? req.pickup()
                : new CommonDtos.Location(trip.getOriginAddress(), trip.getOriginLat(), trip.getOriginLng());
        CommonDtos.Location dropoff = req.dropoff() != null ? req.dropoff()
                : new CommonDtos.Location(trip.getDestinationAddress(), trip.getDestinationLat(), trip.getDestinationLng());
        if (req.pickup() != null || req.dropoff() != null) {
            validateOnRoute(trip, pickup, dropoff);
        }

        Booking b = new Booking(tripId, passengerId);
        b.setSeats(req.seats());
        b.setPickupAddress(pickup.address().trim());
        b.setPickupLat(pickup.lat());
        b.setPickupLng(pickup.lng());
        b.setDropoffAddress(dropoff.address().trim());
        b.setDropoffLat(dropoff.lat());
        b.setDropoffLng(dropoff.lng());
        b.setPricePerSeat(trip.getPricePerSeat());
        b.setTotalAmount(trip.getPricePerSeat().multiply(BigDecimal.valueOf(req.seats())));
        b.setMessage(AuthService.blankToNull(req.message()));
        if (trip.isBike()) {
            // Shown to the passenger once accepted; the rider enters it at pickup to start the ride.
            b.setPickupCode(String.format("%04d", PICKUP_CODES.nextInt(10_000)));
        }
        try {
            b = bookings.saveAndFlush(b);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("DUPLICATE_BOOKING", "You already have an active request for this trip");
        }
        return b;
    }

    @Transactional
    public BookingDtos.BookingResponse accept(UUID driverId, UUID bookingId) {
        Booking b = bookings.findByIdForUpdate(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        Trip trip = driverTrip(driverId, b);
        if (b.getStatus() != Booking.Status.PENDING) {
            throw ApiException.conflict("BOOKING_NOT_PENDING", "This request has already been " + b.getStatus().name().toLowerCase());
        }
        if (trip.getStatus() != Trip.Status.PUBLISHED || !trip.getDepartureAt().isAfter(Instant.now())) {
            throw ApiException.conflict("TRIP_NOT_BOOKABLE", "This trip is no longer accepting bookings");
        }
        b.setStatus(Booking.Status.ACCEPTED);
        b.setDecidedAt(Instant.now());
        // Flushes the booking change, then takes the seats atomically. 0 rows = not enough seats left:
        // the exception rolls back the whole transaction, including the status change above.
        if (trips.reserveSeats(trip.getId(), b.getSeats()) == 0) {
            throw ApiException.conflict("NOT_ENOUGH_SEATS", "Not enough seats left to accept this request");
        }
        notifications.notify(b.getPassengerId(), NotificationService.BOOKING_ACCEPTED, "Booking confirmed",
                "Your seat on " + TripMapper.title(trip) + " is confirmed.",
                Map.of("tripId", trip.getId().toString(), "bookingId", bookingId.toString()));
        return bookingMapper.toResponse(bookings.findById(bookingId).orElseThrow(), driverId);
    }

    @Transactional
    public BookingDtos.BookingResponse reject(UUID driverId, UUID bookingId, String reason) {
        Booking b = bookings.findByIdForUpdate(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        Trip trip = driverTrip(driverId, b);
        if (b.getStatus() != Booking.Status.PENDING) {
            throw ApiException.conflict("BOOKING_NOT_PENDING", "Only pending requests can be rejected");
        }
        b.setStatus(Booking.Status.REJECTED);
        b.setDecidedAt(Instant.now());
        b.setCancellationReason(AuthService.blankToNull(reason));
        notifications.notify(b.getPassengerId(), NotificationService.BOOKING_REJECTED, "Request declined",
                "Your request for " + TripMapper.title(trip) + " was declined.",
                Map.of("tripId", trip.getId().toString(), "bookingId", bookingId.toString()));
        return bookingMapper.toResponse(b, driverId);
    }

    /**
     * Passenger or driver cancels. An accepted booking gives its seats back. Refunds: the driver
     * cancelling refunds 100%; a passenger gets 100% / partial / 0% depending on how long before
     * departure they cancel (configured in app.booking).
     */
    @Transactional
    public BookingDtos.CancelResult cancel(UUID userId, UUID bookingId, String reason) {
        Booking b = bookings.findByIdForUpdate(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        Trip trip = trips.findById(b.getTripId()).orElseThrow(() -> ApiException.notFound("Trip"));
        boolean byPassenger = b.getPassengerId().equals(userId);
        boolean byDriver = trip.getDriverId().equals(userId);
        if (!byPassenger && !byDriver) {
            throw ApiException.notFound("Booking");
        }
        if (!b.getStatus().isActive()) {
            throw ApiException.conflict("BOOKING_NOT_ACTIVE", "This booking can no longer be cancelled");
        }
        if (trip.getStatus() == Trip.Status.IN_PROGRESS || trip.getStatus() == Trip.Status.COMPLETED) {
            throw ApiException.conflict("TRIP_ALREADY_STARTED", "The trip has already started");
        }
        boolean wasAccepted = b.getStatus() == Booking.Status.ACCEPTED;
        Instant now = Instant.now();
        b.setStatus(Booking.Status.CANCELLED);
        b.setCancelledBy(userId);
        b.setCancelledAt(now);
        b.setCancellationReason(AuthService.blankToNull(reason));
        bookings.flush();
        if (wasAccepted) {
            trips.releaseSeats(trip.getId(), b.getSeats());
        }
        int percent = byDriver ? 100 : refundPercent(trip.getDepartureAt(), now);
        PaymentService.RefundOutcome refund = payments.requestRefund(bookingId, percent);

        UUID other = byPassenger ? trip.getDriverId() : b.getPassengerId();
        String who = byPassenger ? name(b.getPassengerId()) : "The driver";
        String refundText = refund.amount().signum() > 0 ? " A refund of ₹" + refund.amount() + " is on its way." : "";
        notifications.notify(other, NotificationService.BOOKING_CANCELLED, "Booking cancelled",
                who + " cancelled the booking for " + TripMapper.title(trip) + "." + (byDriver ? refundText : ""),
                Map.of("tripId", trip.getId().toString(), "bookingId", bookingId.toString()));
        Booking fresh = bookings.findById(bookingId).orElseThrow();
        return new BookingDtos.CancelResult(bookingMapper.toResponse(fresh, trip.getDriverId()), refund.amount(),
                refund.status());
    }

    int refundPercent(Instant departure, Instant now) {
        long hours = Duration.between(now, departure).toHours();
        AppProperties.Booking policy = props.booking();
        if (hours >= policy.fullRefundHoursBefore()) {
            return 100;
        }
        if (hours >= policy.partialRefundHoursBefore()) {
            return policy.partialRefundPercent();
        }
        return 0;
    }

    @Transactional(readOnly = true)
    public BookingDtos.MyBookingResponse get(UUID userId, UUID bookingId) {
        Booking b = bookings.findById(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        Trip trip = trips.findById(b.getTripId()).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!b.getPassengerId().equals(userId) && !trip.getDriverId().equals(userId)) {
            throw ApiException.notFound("Booking");
        }
        boolean passengerSees = b.getPassengerId().equals(userId) && b.getStatus() == Booking.Status.ACCEPTED;
        return new BookingDtos.MyBookingResponse(bookingMapper.toResponse(b, trip.getDriverId()),
                tripMapper.toResponse(trip, b.getPassengerId()), canReview(userId, b),
                passengerSees ? b.getPickupCode() : null, b.getPlateConfirmedAt() != null);
    }

    /** Bike rides: the passenger confirms the number plate matches the bike that came to pick them up. */
    @Transactional
    public BookingDtos.MyBookingResponse confirmPlate(UUID passengerId, UUID bookingId) {
        Booking b = bookings.findById(bookingId).filter(x -> x.getPassengerId().equals(passengerId))
                .orElseThrow(() -> ApiException.notFound("Booking"));
        if (b.getStatus() != Booking.Status.ACCEPTED) {
            throw ApiException.conflict("BOOKING_NOT_ACCEPTED", "Only a confirmed ride can be checked");
        }
        if (b.getPlateConfirmedAt() == null) {
            b.setPlateConfirmedAt(Instant.now());
            Trip trip = trips.findById(b.getTripId()).orElseThrow(() -> ApiException.notFound("Trip"));
            notifications.notify(trip.getDriverId(), NotificationService.TRIP_UPDATED, "Passenger checked your plate",
                    "Your passenger confirmed the number plate. Ask for the 4-digit pickup code to start the ride.",
                    Map.of("tripId", trip.getId().toString(), "bookingId", b.getId().toString()));
        }
        return get(passengerId, bookingId);
    }

    /** Passenger's bookings. scope: upcoming (pending/accepted) or past (everything else). */
    @Transactional(readOnly = true)
    public List<BookingDtos.MyBookingResponse> mine(UUID passengerId, String scope) {
        List<Booking.Status> statuses = "past".equalsIgnoreCase(scope)
                ? List.of(Booking.Status.REJECTED, Booking.Status.CANCELLED, Booking.Status.COMPLETED)
                : ACTIVE;
        List<Booking> list = new ArrayList<>(bookings.findForPassenger(passengerId, statuses, FAR_PAST, FAR_FUTURE));
        if ("past".equalsIgnoreCase(scope)) {
            java.util.Collections.reverse(list);
        }
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, Trip> tripById = trips.findAllById(list.stream().map(Booking::getTripId).distinct().toList())
                .stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
        List<Trip> orderedTrips = list.stream().map(b -> tripById.get(b.getTripId())).distinct().toList();
        Map<UUID, TripDtos.TripResponse> tripDtos = tripMapper.toResponses(orderedTrips, passengerId).stream()
                .collect(Collectors.toMap(TripDtos.TripResponse::id, Function.identity()));
        Map<UUID, UUID> driverByTrip = tripById.values().stream().collect(Collectors.toMap(Trip::getId, Trip::getDriverId));
        List<BookingDtos.BookingResponse> mapped = bookingMapper.toResponses(list, driverByTrip);
        List<BookingDtos.MyBookingResponse> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            result.add(new BookingDtos.MyBookingResponse(mapped.get(i), tripDtos.get(list.get(i).getTripId()),
                    canReview(passengerId, list.get(i))));
        }
        return result;
    }

    /** All requests for one of the driver's trips. */
    @Transactional(readOnly = true)
    public List<BookingDtos.BookingResponse> forTrip(UUID driverId, UUID tripId) {
        Trip trip = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!trip.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Trip");
        }
        return bookingMapper.toResponses(bookings.findByTripIdOrderByCreatedAtAsc(tripId), Map.of(tripId, driverId));
    }

    private boolean canReview(UUID userId, Booking b) {
        return b.getStatus() == Booking.Status.COMPLETED && !reviews.existsByBookingIdAndReviewerId(b.getId(), userId);
    }

    private void validateOnRoute(Trip trip, CommonDtos.Location pickup, CommonDtos.Location dropoff) {
        TripGeoRepository.Match m = geo.locateOnRoute(trip.getId(), pickup.lat(), pickup.lng(), dropoff.lat(), dropoff.lng());
        int max = props.search().maxRadiusM();
        if (m == null || m.pickupDistanceM() > max || m.dropoffDistanceM() > max) {
            throw ApiException.badRequest("POINTS_NOT_ON_ROUTE", "Pickup and drop-off must be near the driver's route");
        }
        if (m.pickupFraction() >= m.dropoffFraction()) {
            throw ApiException.badRequest("WRONG_DIRECTION", "The drop-off must come after the pickup on this route");
        }
    }

    private Trip driverTrip(UUID driverId, Booking b) {
        Trip trip = trips.findById(b.getTripId()).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!trip.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Booking");
        }
        return trip;
    }

    private String name(UUID userId) {
        return profiles.findById(userId).map(UserProfile::getFullName).orElse("A passenger");
    }

    private static String seatsText(int seats) {
        return seats == 1 ? "1 seat" : seats + " seats";
    }
}
