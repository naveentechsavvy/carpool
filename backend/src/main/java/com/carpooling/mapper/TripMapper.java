package com.carpooling.mapper;

import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Trip;
import com.carpooling.entity.TripStop;
import com.carpooling.entity.Vehicle;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.TripStopRepository;
import com.carpooling.repository.VehicleRepository;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds trip responses for a given viewer, loading drivers, vehicles, stops and the viewer's bookings in bulk. */
@Component
public class TripMapper {

    private final UserMapper users;
    private final VehicleRepository vehicles;
    private final TripStopRepository stops;
    private final BookingRepository bookings;
    private final BookingMapper bookingMapper;

    public TripMapper(UserMapper users, VehicleRepository vehicles, TripStopRepository stops,
                      BookingRepository bookings, BookingMapper bookingMapper) {
        this.users = users;
        this.vehicles = vehicles;
        this.stops = stops;
        this.bookings = bookings;
        this.bookingMapper = bookingMapper;
    }

    public TripDtos.TripResponse toResponse(Trip trip, UUID viewerId) {
        return toResponses(List.of(trip), viewerId).getFirst();
    }

    public List<TripDtos.TripResponse> toResponses(List<Trip> trips, UUID viewerId) {
        if (trips.isEmpty()) {
            return List.of();
        }
        List<UUID> tripIds = trips.stream().map(Trip::getId).toList();
        Map<UUID, CommonDtos.UserSummary> drivers = users.summaries(trips.stream().map(Trip::getDriverId).toList());
        Map<UUID, Vehicle> vehicleById = vehicles.findAllById(trips.stream().map(Trip::getVehicleId).distinct().toList())
                .stream().collect(Collectors.toMap(Vehicle::getId, Function.identity()));
        Map<UUID, List<TripStop>> stopsByTrip = stops.findByTripIdInOrderBySeqAsc(tripIds).stream()
                .collect(Collectors.groupingBy(TripStop::getTripId));

        Map<UUID, Booking> myBookingByTrip = new HashMap<>();
        if (viewerId != null) {
            for (Booking b : bookings.findByPassengerIdAndTripIdInOrderByCreatedAtDesc(viewerId, tripIds)) {
                myBookingByTrip.putIfAbsent(b.getTripId(), b);
            }
        }
        Map<UUID, UUID> driverByTrip = trips.stream().collect(Collectors.toMap(Trip::getId, Trip::getDriverId));
        Map<UUID, BookingDtos.BookingResponse> myBookingDtos = new HashMap<>();
        List<Booking> mine = List.copyOf(myBookingByTrip.values());
        List<BookingDtos.BookingResponse> mapped = bookingMapper.toResponses(mine, driverByTrip);
        for (int i = 0; i < mine.size(); i++) {
            myBookingDtos.put(mine.get(i).getTripId(), mapped.get(i));
        }

        return trips.stream().map(t -> {
            Booking my = myBookingByTrip.get(t.getId());
            boolean showRegistration = t.getDriverId().equals(viewerId)
                    || (my != null && (my.getStatus() == Booking.Status.ACCEPTED || my.getStatus() == Booking.Status.COMPLETED));
            return new TripDtos.TripResponse(
                    t.getId(), drivers.get(t.getDriverId()),
                    VehicleMapper.summary(vehicleById.get(t.getVehicleId()), showRegistration),
                    new CommonDtos.Location(t.getOriginAddress(), t.getOriginLat(), t.getOriginLng()),
                    new CommonDtos.Location(t.getDestinationAddress(), t.getDestinationLat(), t.getDestinationLng()),
                    stopsByTrip.getOrDefault(t.getId(), List.of()).stream()
                            .map(s -> new TripDtos.StopResponse(s.getSeq(), s.getAddress(), s.getLat(), s.getLng()))
                            .toList(),
                    t.getDepartureAt(), t.getSeatsTotal(), t.getSeatsAvailable(), t.getPricePerSeat(), t.getCurrency(),
                    t.getDescription(), preferences(t), t.getStatus(), t.getCancellationReason(),
                    t.getRouteDistanceM(), t.getRouteDurationS(), t.getRouteSource(),
                    t.getRouteDurationS() == null ? null : t.getDepartureAt().plusSeconds(t.getRouteDurationS()),
                    myBookingDtos.get(t.getId()), t.getCreatedAt(), t.getSeriesId());
        }).toList();
    }

    public static TripDtos.Preferences preferences(Trip t) {
        return new TripDtos.Preferences(t.isSmokingAllowed(), t.isPetsAllowed(), t.isMusicAllowed(),
                t.isLuggageAllowed(), t.isWomenOnly(), t.isSpareHelmet());
    }

    public static String title(Trip t) {
        return shortPlace(t.getOriginAddress()) + " → " + shortPlace(t.getDestinationAddress());
    }

    /** First part of an address ("MG Road, Bengaluru, Karnataka" -> "MG Road"). */
    public static String shortPlace(String address) {
        if (address == null) {
            return "";
        }
        int comma = address.indexOf(',');
        return comma > 0 ? address.substring(0, comma).trim() : address.trim();
    }
}
