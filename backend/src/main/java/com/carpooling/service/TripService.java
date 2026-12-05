package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.dto.UserDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Trip;
import com.carpooling.entity.TripStop;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.Vehicle;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.RoutingClient;
import com.carpooling.mapper.TripMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.TripGeoRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.TripStopRepository;
import com.carpooling.repository.UserBlockRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.repository.VehicleRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TripService {

    static final Duration MIN_LEAD_TIME = Duration.ofMinutes(10);
    static final Duration MAX_ADVANCE = Duration.ofDays(90);
    static final Duration START_WINDOW = Duration.ofHours(2);
    static final double MIN_TRIP_METERS = 500;
    private static final List<Booking.Status> ACTIVE = List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED);

    private final TripRepository trips;
    private final TripStopRepository stops;
    private final TripGeoRepository geo;
    private final VehicleRepository vehicles;
    private final BookingRepository bookings;
    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final UserBlockRepository blocks;
    private final RoutingClient routing;
    private final UserService userService;
    private final PaymentService payments;
    private final NotificationService notifications;
    private final AuditService audit;
    private final TripMapper mapper;
    private final TransactionTemplate tx;
    private final WomenVerificationService women;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final DriverPlanService plans;
    private final AppProperties props;

    public TripService(TripRepository trips, TripStopRepository stops, TripGeoRepository geo, VehicleRepository vehicles,
                       BookingRepository bookings, UserRepository users, UserProfileRepository profiles,
                       UserBlockRepository blocks, RoutingClient routing, UserService userService,
                       PaymentService payments, NotificationService notifications, AuditService audit,
                       TripMapper mapper, TransactionTemplate tx, WomenVerificationService women,
                       AppProperties props, org.springframework.context.ApplicationEventPublisher events,
                       DriverPlanService plans) {
        this.plans = plans;
        this.events = events;
        this.women = women;
        this.trips = trips;
        this.stops = stops;
        this.geo = geo;
        this.vehicles = vehicles;
        this.bookings = bookings;
        this.users = users;
        this.profiles = profiles;
        this.blocks = blocks;
        this.routing = routing;
        this.userService = userService;
        this.payments = payments;
        this.notifications = notifications;
        this.audit = audit;
        this.mapper = mapper;
        this.tx = tx;
        this.props = props;
    }

    /** Route computed before the transaction, so a slow routing server never holds a DB connection. */
    private record PlannedRoute(String geoJson, String source, Integer distanceM, Integer durationS) {
    }

    // ------------------------------------------------------------------ create / edit

    public TripDtos.TripResponse create(UUID driverId, TripDtos.CreateTripRequest req) {
        return create(driverId, req, null);
    }

    /** Same as {@link #create(UUID, TripDtos.CreateTripRequest)}; {@code seriesId} links a repeat-ride day to its series. */
    public TripDtos.TripResponse create(UUID driverId, TripDtos.CreateTripRequest req, UUID seriesId) {
        boolean publish = req.publish() == null || req.publish();
        validateDeparture(req.departureAt());
        List<CommonDtos.Location> stopList = req.stops() == null ? List.of() : req.stops();
        validateStops(stopList);
        Vehicle vehicle = usableVehicle(driverId, req.vehicleId());
        boolean bike = isBike(vehicle);
        validateSeats(req.seats(), vehicle);
        if (publish) {
            requireCanPublish(driverId, bike);
        }
        validateDistinctEnds(req.origin(), req.destination());
        PlannedRoute route = planRoute(req.origin(), stopList, req.destination());
        if (bike) {
            checkBikeRules(routeKm(route.distanceM(), req.origin(), req.destination()), req.pricePerSeat());
        }

        UUID tripId = tx.execute(status -> {
            Trip t = new Trip(driverId);
            t.setSeriesId(seriesId);
            t.setVehicleId(vehicle.getId());
            applyEnds(t, req.origin(), req.destination());
            t.setDepartureAt(req.departureAt());
            t.setSeatsTotal(req.seats());
            t.setSeatsAvailable(req.seats());
            t.setPricePerSeat(req.pricePerSeat());
            t.setDescription(AuthService.blankToNull(req.description()));
            applyPreferences(t, req.preferences(), driverId);
            t.setVehicleKind(bike ? "BIKE" : "CAR");
            t.setSpareHelmet(bike && req.preferences() != null && req.preferences().helmet());
            t.setStatus(publish ? Trip.Status.PUBLISHED : Trip.Status.DRAFT);
            t = trips.saveAndFlush(t);
            saveStops(t.getId(), stopList);
            geo.saveRoute(t.getId(), route.geoJson(), route.source(), route.distanceM(), route.durationS());
            audit.record(driverId, publish ? "TRIP_PUBLISHED" : "TRIP_DRAFTED", "TRIP", t.getId(), TripMapper.title(t));
            if (publish) {
                events.publishEvent(new RideRequestService.TripPublishedEvent(t.getId()));
            }
            return t.getId();
        });
        return get(driverId, tripId);
    }

    public TripDtos.TripResponse update(UUID driverId, UUID tripId, TripDtos.UpdateTripRequest req) {
        Trip current = ownedTrip(driverId, tripId);
        if (current.getStatus() != Trip.Status.DRAFT && current.getStatus() != Trip.Status.PUBLISHED) {
            throw ApiException.conflict("TRIP_NOT_EDITABLE", "Only draft or published trips can be edited");
        }
        boolean hasBookings = bookings.existsByTripIdAndStatusIn(tripId, ACTIVE);
        boolean routeChange = req.origin() != null || req.destination() != null || req.stops() != null;
        boolean lockedFieldChange = routeChange || req.departureAt() != null || req.pricePerSeat() != null
                || req.vehicleId() != null;
        if (hasBookings && lockedFieldChange) {
            throw ApiException.conflict("TRIP_HAS_BOOKINGS",
                    "Route, time, price and vehicle can't change while there are booking requests. Cancel the trip instead.");
        }
        if (req.departureAt() != null) {
            validateDeparture(req.departureAt());
        }
        Vehicle vehicle = usableVehicle(driverId, req.vehicleId() != null ? req.vehicleId() : current.getVehicleId());
        boolean bike = isBike(vehicle);
        if (req.vehicleId() != null && current.getStatus() == Trip.Status.PUBLISHED) {
            requireCanPublish(driverId, bike);
        }

        CommonDtos.Location origin = req.origin() != null ? req.origin()
                : new CommonDtos.Location(current.getOriginAddress(), current.getOriginLat(), current.getOriginLng());
        CommonDtos.Location destination = req.destination() != null ? req.destination()
                : new CommonDtos.Location(current.getDestinationAddress(), current.getDestinationLat(), current.getDestinationLng());
        List<CommonDtos.Location> stopList = req.stops() != null ? req.stops()
                : stops.findByTripIdOrderBySeqAsc(tripId).stream()
                .map(s -> new CommonDtos.Location(s.getAddress(), s.getLat(), s.getLng())).toList();
        PlannedRoute route = null;
        if (routeChange) {
            validateStops(stopList);
            validateDistinctEnds(origin, destination);
            route = planRoute(origin, stopList, destination);
        }
        PlannedRoute finalRoute = route;
        if (bike && (routeChange || req.pricePerSeat() != null || req.vehicleId() != null)) {
            Integer metres = route != null ? route.distanceM() : current.getRouteDistanceM();
            checkBikeRules(routeKm(metres, origin, destination),
                    req.pricePerSeat() != null ? req.pricePerSeat() : current.getPricePerSeat());
        }

        tx.executeWithoutResult(status -> {
            Trip t = trips.findByIdForUpdate(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
            if (req.seats() != null) {
                validateSeats(req.seats(), vehicle);
                int booked = t.seatsBooked();
                if (req.seats() < booked) {
                    throw ApiException.conflict("SEATS_BELOW_BOOKED", booked + " seats are already booked");
                }
                t.setSeatsTotal(req.seats());
                t.setSeatsAvailable((short) (req.seats() - booked));
            } else if (t.getSeatsTotal() > vehicle.getSeatCapacity() - 1) {
                throw ApiException.badRequest("TOO_MANY_SEATS", "This vehicle can offer at most "
                        + (vehicle.getSeatCapacity() - 1) + " seats");
            }
            t.setVehicleId(vehicle.getId());
            t.setVehicleKind(bike ? "BIKE" : "CAR");
            if (!bike) {
                t.setSpareHelmet(false);
            } else if (req.preferences() != null) {
                t.setSpareHelmet(req.preferences().helmet());
            }
            if (req.departureAt() != null) {
                t.setDepartureAt(req.departureAt());
                t.setReminderSentAt(null);
            }
            if (req.pricePerSeat() != null) {
                t.setPricePerSeat(req.pricePerSeat());
            }
            if (req.description() != null) {
                t.setDescription(AuthService.blankToNull(req.description()));
            }
            if (req.preferences() != null) {
                applyPreferences(t, req.preferences(), driverId);
            }
            if (finalRoute != null) {
                applyEnds(t, origin, destination);
                trips.saveAndFlush(t);
                stops.deleteByTripId(tripId);
                saveStops(tripId, stopList);
                geo.saveRoute(tripId, finalRoute.geoJson(), finalRoute.source(), finalRoute.distanceM(), finalRoute.durationS());
            }
            if (hasBookings) {
                for (Booking b : bookings.findByTripIdAndStatusIn(tripId, List.of(Booking.Status.ACCEPTED))) {
                    notifications.notify(b.getPassengerId(), NotificationService.TRIP_UPDATED, "Trip details updated",
                            "The driver updated " + TripMapper.title(t) + ". Please check the details.",
                            Map.of("tripId", tripId.toString()));
                }
            }
        });
        return get(driverId, tripId);
    }

    @Transactional
    public TripDtos.TripResponse publish(UUID driverId, UUID tripId) {
        Trip t = ownedTrip(driverId, tripId);
        if (t.getStatus() != Trip.Status.DRAFT) {
            throw ApiException.conflict("NOT_A_DRAFT", "Only draft trips can be published");
        }
        validateDeparture(t.getDepartureAt());
        Vehicle v = usableVehicle(driverId, t.getVehicleId());
        requireCanPublish(driverId, isBike(v));
        validateSeats(t.getSeatsTotal(), v);
        t.setStatus(Trip.Status.PUBLISHED);
        audit.record(driverId, "TRIP_PUBLISHED", "TRIP", tripId, TripMapper.title(t));
        events.publishEvent(new RideRequestService.TripPublishedEvent(tripId));
        trips.flush();
        return mapper.toResponse(t, driverId);
    }

    // ------------------------------------------------------------------ lifecycle

    @Transactional
    public TripDtos.TripResponse cancel(UUID driverId, UUID tripId, String reason) {
        Trip t = trips.findByIdForUpdate(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!t.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Trip");
        }
        cancelTrip(t, driverId, reason, false);
        return mapper.toResponse(t, driverId);
    }

    /** Cancels the trip and all its active bookings (full refund). Used by the driver and by admins. */
    @Transactional
    public void cancelTrip(Trip t, UUID actorId, String reason, boolean byAdmin) {
        if (t.getStatus() != Trip.Status.DRAFT && t.getStatus() != Trip.Status.PUBLISHED) {
            throw ApiException.conflict("TRIP_NOT_CANCELLABLE", "This trip can no longer be cancelled");
        }
        String why = AuthService.blankToNull(reason) == null
                ? (byAdmin ? "Cancelled by the platform" : "Cancelled by the driver") : reason.trim();
        t.setStatus(Trip.Status.CANCELLED);
        t.setCancellationReason(why);
        Instant now = Instant.now();
        for (Booking b : bookings.findByTripIdAndStatusIn(t.getId(), ACTIVE)) {
            b.setStatus(Booking.Status.CANCELLED);
            b.setCancelledBy(t.getDriverId());
            b.setCancellationReason(why);
            b.setCancelledAt(now);
            PaymentService.RefundOutcome refund = payments.requestRefund(b.getId(), 100);
            String refundText = refund.amount().signum() > 0 ? " A full refund of ₹" + refund.amount() + " is on its way." : "";
            notifications.notify(b.getPassengerId(), NotificationService.TRIP_CANCELLED, "Trip cancelled",
                    TripMapper.title(t) + " was cancelled: " + why + "." + refundText,
                    Map.of("tripId", t.getId().toString(), "bookingId", b.getId().toString()));
        }
        audit.record(actorId, byAdmin ? "TRIP_CANCELLED_BY_ADMIN" : "TRIP_CANCELLED", "TRIP", t.getId(), why);
        if (byAdmin) {
            notifications.notify(t.getDriverId(), NotificationService.TRIP_CANCELLED, "Trip cancelled by the platform",
                    TripMapper.title(t) + " was cancelled: " + why, Map.of("tripId", t.getId().toString()));
        }
    }

    @Transactional
    public TripDtos.TripResponse start(UUID driverId, UUID tripId) {
        return start(driverId, tripId, null);
    }

    /** Bike rides with a passenger need the passenger's 4-digit pickup code, so the ride starts with the right person. */
    @Transactional
    public TripDtos.TripResponse start(UUID driverId, UUID tripId, String pickupCode) {
        Trip t = trips.findByIdForUpdate(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!t.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Trip");
        }
        if (t.getStatus() != Trip.Status.PUBLISHED) {
            throw ApiException.conflict("TRIP_NOT_STARTABLE", "Only published trips can be started");
        }
        if (Instant.now().isBefore(t.getDepartureAt().minus(START_WINDOW))) {
            throw ApiException.conflict("TOO_EARLY", "You can start the trip up to 2 hours before departure");
        }
        if (t.isBike()) {
            for (Booking b : bookings.findByTripIdAndStatusIn(tripId, List.of(Booking.Status.ACCEPTED))) {
                if (b.getPickupCode() != null && !b.getPickupCode().equals(pickupCode == null ? null : pickupCode.trim())) {
                    throw ApiException.badRequest("PICKUP_CODE_REQUIRED",
                            "Ask your passenger for the 4-digit pickup code shown in their app");
                }
            }
        }
        t.setStatus(Trip.Status.IN_PROGRESS);
        for (Booking b : bookings.findByTripIdAndStatusIn(tripId, List.of(Booking.Status.ACCEPTED))) {
            notifications.notify(b.getPassengerId(), NotificationService.TRIP_STARTED, "Your trip has started",
                    "The driver has started " + TripMapper.title(t) + ".", Map.of("tripId", tripId.toString()));
        }
        audit.record(driverId, "TRIP_STARTED", "TRIP", tripId, null);
        return mapper.toResponse(t, driverId);
    }

    @Transactional
    public TripDtos.TripResponse complete(UUID driverId, UUID tripId) {
        Trip t = trips.findByIdForUpdate(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!t.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Trip");
        }
        if (t.getStatus() != Trip.Status.IN_PROGRESS) {
            throw ApiException.conflict("TRIP_NOT_IN_PROGRESS", "Start the trip before completing it");
        }
        t.setStatus(Trip.Status.COMPLETED);
        Instant now = Instant.now();
        for (Booking b : bookings.findByTripIdAndStatusIn(tripId, ACTIVE)) {
            if (b.getStatus() == Booking.Status.ACCEPTED) {
                b.setStatus(Booking.Status.COMPLETED);
                b.setCompletedAt(now);
                notifications.notify(b.getPassengerId(), NotificationService.TRIP_COMPLETED, "Trip completed",
                        "You have arrived. Please rate your driver.",
                        Map.of("tripId", tripId.toString(), "bookingId", b.getId().toString()));
            } else {
                b.setStatus(Booking.Status.CANCELLED);
                b.setCancellationReason("The trip has finished");
                b.setCancelledAt(now);
            }
        }
        audit.record(driverId, "TRIP_COMPLETED", "TRIP", tripId, null);
        events.publishEvent(new DriverPlanService.TripCompletedEvent(tripId));
        return mapper.toResponse(t, driverId);
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public TripDtos.TripResponse get(UUID viewerId, UUID tripId) {
        Trip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        boolean isDriver = t.getDriverId().equals(viewerId);
        if (!isDriver && (t.getStatus() == Trip.Status.DRAFT || blocks.blockedEitherWay(viewerId, t.getDriverId()))) {
            throw ApiException.notFound("Trip");
        }
        return mapper.toResponse(t, viewerId);
    }

    @Transactional(readOnly = true)
    public List<TripDtos.TripResponse> upcomingForDriver(UUID driverId) {
        return mapper.toResponses(trips.findByDriverAndStatuses(driverId,
                List.of(Trip.Status.DRAFT, Trip.Status.PUBLISHED, Trip.Status.IN_PROGRESS)), driverId);
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<TripDtos.TripResponse> historyForDriver(UUID driverId, int page, int size) {
        var result = trips.findByDriverIdOrderByDepartureAtDesc(driverId, PageRequest.of(page, size));
        List<TripDtos.TripResponse> items = mapper.toResponses(result.getContent(), driverId);
        return CommonDtos.PageResponse.of(items, page, size, result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public TripDtos.RouteResponse route(UUID viewerId, UUID tripId) {
        Trip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!t.getDriverId().equals(viewerId) && t.getStatus() == Trip.Status.DRAFT) {
            throw ApiException.notFound("Trip");
        }
        return new TripDtos.RouteResponse(tripId, t.getRouteSource(), geo.routeCoordinates(tripId));
    }

    /**
     * Safety feature: who is on this trip. Only the driver and confirmed passengers can see it, and
     * phone numbers are shared only among them.
     */
    @Transactional(readOnly = true)
    public List<TripDtos.ParticipantResponse> participants(UUID viewerId, UUID tripId) {
        Trip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        List<Booking> confirmed = bookings.findByTripIdAndStatusIn(tripId,
                List.of(Booking.Status.ACCEPTED, Booking.Status.COMPLETED));
        boolean allowed = t.getDriverId().equals(viewerId)
                || confirmed.stream().anyMatch(b -> b.getPassengerId().equals(viewerId));
        if (!allowed) {
            throw ApiException.forbidden("Only the driver and confirmed passengers can see trip participants");
        }
        List<UUID> ids = new ArrayList<>();
        ids.add(t.getDriverId());
        confirmed.forEach(b -> ids.add(b.getPassengerId()));
        Map<UUID, User> userById = new java.util.HashMap<>();
        users.findAllById(ids).forEach(u -> userById.put(u.getId(), u));
        Map<UUID, String> names = new java.util.HashMap<>();
        profiles.findByUserIdIn(ids).forEach(p -> names.put(p.getUserId(), p.getFullName()));

        List<TripDtos.ParticipantResponse> result = new ArrayList<>();
        result.add(new TripDtos.ParticipantResponse(t.getDriverId(), names.get(t.getDriverId()),
                phone(userById.get(t.getDriverId())), "DRIVER", (short) 0, t.getOriginAddress(), t.getDestinationAddress()));
        for (Booking b : confirmed) {
            result.add(new TripDtos.ParticipantResponse(b.getPassengerId(), names.get(b.getPassengerId()),
                    phone(userById.get(b.getPassengerId())), "PASSENGER", b.getSeats(), b.getPickupAddress(),
                    b.getDropoffAddress()));
        }
        return result;
    }

    // ------------------------------------------------------------------ helpers

    Trip ownedTrip(UUID driverId, UUID tripId) {
        Trip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!t.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Trip");
        }
        return t;
    }

    private void requireCanPublish(UUID driverId, boolean bike) {
        UserDtos.DriverStatus s = userService.driverStatus(driverId);
        if (bike ? !s.canRideBike() : !s.canDriveCar()) {
            throw ApiException.forbidden(!props.trips().requireVerifiedDriver()
                    ? "Add a vehicle before publishing trips"
                    : bike
                    ? "Your licence must be approved for bikes, and your bike verified, before you can offer bike rides"
                    : "Your driving licence and vehicle must be verified by our team before you can publish trips");
        }
    }

    static boolean isBike(Vehicle v) {
        return v.getVehicleType() == Vehicle.Type.BIKE;
    }

    /** Road distance in km (or the straight line when no road route was found). */
    private double routeKm(Integer metres, CommonDtos.Location from, CommonDtos.Location to) {
        double m = metres != null ? metres : geo.distanceMeters(from.lat(), from.lng(), to.lat(), to.lng());
        return m / 1000.0;
    }

    /** Bike rides stay short and cost-sharing (not a bike taxi): admin settings for the longest ride and price per km. */
    private void checkBikeRules(double km, java.math.BigDecimal price) {
        DriverPlanService.BikeRules rules = plans.bikeRules();
        if (km > rules.maxKm()) {
            throw ApiException.badRequest("BIKE_TOO_FAR", "Bike rides can be at most " + rules.maxKm() + " km. This one is "
                    + Math.round(km) + " km.");
        }
        // At least ₹20, so very short rides can still cover something.
        java.math.BigDecimal cap = rules.maxPricePerKm().multiply(java.math.BigDecimal.valueOf(Math.ceil(km)))
                .max(java.math.BigDecimal.valueOf(20));
        if (price != null && price.compareTo(cap) > 0) {
            throw ApiException.badRequest("BIKE_PRICE_TOO_HIGH", "For bike rides the price can be at most ₹"
                    + cap.setScale(0, java.math.RoundingMode.DOWN).toPlainString() + " for this distance (₹"
                    + rules.maxPricePerKm().stripTrailingZeros().toPlainString() + " per km), so it stays cost-sharing");
        }
    }

    private Vehicle usableVehicle(UUID driverId, UUID vehicleId) {
        Vehicle v = vehicles.findByIdAndOwnerId(vehicleId, driverId)
                .orElseThrow(() -> ApiException.badRequest("VEHICLE_REQUIRED", "Choose one of your vehicles"));
        if (!v.isActive()) {
            throw ApiException.badRequest("VEHICLE_REQUIRED", "This vehicle has been removed");
        }
        return v;
    }

    private static void validateSeats(short seats, Vehicle v) {
        if (seats > v.getSeatCapacity() - 1) {
            throw ApiException.badRequest("TOO_MANY_SEATS",
                    "This vehicle can offer at most " + (v.getSeatCapacity() - 1) + " seats (one is the driver's)");
        }
    }

    private static void validateDeparture(Instant departureAt) {
        Instant now = Instant.now();
        if (departureAt.isBefore(now.plus(MIN_LEAD_TIME))) {
            throw ApiException.badRequest("DEPARTURE_TOO_SOON", "Departure must be at least 10 minutes from now");
        }
        if (departureAt.isAfter(now.plus(MAX_ADVANCE))) {
            throw ApiException.badRequest("DEPARTURE_TOO_FAR", "Trips can be published up to 90 days in advance");
        }
    }

    private void validateStops(List<CommonDtos.Location> stopList) {
        if (stopList.size() > props.trips().maxStops()) {
            throw ApiException.badRequest("TOO_MANY_STOPS", "At most " + props.trips().maxStops() + " stops are allowed");
        }
    }

    /** Uses PostGIS (ST_Distance on geography) to reject trips whose start and end are the same place. */
    private void validateDistinctEnds(CommonDtos.Location a, CommonDtos.Location b) {
        if (geo.distanceMeters(a.lat(), a.lng(), b.lat(), b.lng()) < MIN_TRIP_METERS) {
            throw ApiException.badRequest("TRIP_TOO_SHORT", "Pickup and destination must be at least 500 m apart");
        }
    }

    private PlannedRoute planRoute(CommonDtos.Location origin, List<CommonDtos.Location> stopList,
                                   CommonDtos.Location destination) {
        List<RoutingClient.LatLng> points = new ArrayList<>();
        points.add(new RoutingClient.LatLng(origin.lat(), origin.lng()));
        stopList.forEach(s -> points.add(new RoutingClient.LatLng(s.lat(), s.lng())));
        points.add(new RoutingClient.LatLng(destination.lat(), destination.lng()));
        return routing.route(points)
                .map(r -> new PlannedRoute(r.geoJson(), Trip.RouteSource.OSRM.name(), r.distanceM(), r.durationS()))
                .orElseGet(() -> new PlannedRoute(routing.straightLine(points), Trip.RouteSource.STRAIGHT_LINE.name(),
                        null, null));
    }

    private void saveStops(UUID tripId, List<CommonDtos.Location> stopList) {
        short seq = 1;
        for (CommonDtos.Location s : stopList) {
            stops.save(new TripStop(tripId, seq++, s.address().trim(), s.lat(), s.lng()));
        }
        stops.flush();
    }

    private static void applyEnds(Trip t, CommonDtos.Location origin, CommonDtos.Location destination) {
        t.setOriginAddress(origin.address().trim());
        t.setOriginLat(origin.lat());
        t.setOriginLng(origin.lng());
        t.setDestinationAddress(destination.address().trim());
        t.setDestinationLat(destination.lat());
        t.setDestinationLng(destination.lng());
    }

    private void applyPreferences(Trip t, TripDtos.Preferences p, UUID driverId) {
        // "Accept only female passengers" makes every trip of this driver women-only.
        boolean forced = women.femalePassengersOnly(driverId);
        if (p == null) {
            if (forced) {
                t.setWomenOnly(true);
            }
            return;
        }
        if (p.women() && !women.isVerifiedWoman(driverId)) {
            throw ApiException.badRequest("WOMEN_ONLY_NOT_ALLOWED",
                    "Women-only rides can be offered only by women verified for the women-only section");
        }
        t.setSmokingAllowed(p.smoking());
        t.setPetsAllowed(p.pets());
        t.setMusicAllowed(p.music());
        t.setLuggageAllowed(p.luggage());
        t.setWomenOnly(p.women() || forced);
    }

    private static String phone(User u) {
        return u == null ? null : u.getPhone();
    }
}
