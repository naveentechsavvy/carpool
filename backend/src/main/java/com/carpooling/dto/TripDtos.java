package com.carpooling.dto;

import com.carpooling.dto.CommonDtos.Location;
import com.carpooling.entity.Trip;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TripDtos {

    private TripDtos() {
    }

    /** Ride preferences. Omitted flags take their defaults (music and luggage on, the rest off). */
    /** Bike rides: the 4-digit code the passenger shows at pickup. */
    public record StartTripRequest(@jakarta.validation.constraints.Size(max = 4) String pickupCode) {
    }

    /** {@code spareHelmet}: bike rides only, the rider carries a helmet for the passenger. */
    public record Preferences(Boolean smokingAllowed, Boolean petsAllowed, Boolean musicAllowed,
                              Boolean luggageAllowed, Boolean womenOnly, Boolean spareHelmet) {
        public Preferences(Boolean smokingAllowed, Boolean petsAllowed, Boolean musicAllowed, Boolean luggageAllowed,
                           Boolean womenOnly) {
            this(smokingAllowed, petsAllowed, musicAllowed, luggageAllowed, womenOnly, null);
        }

        public boolean helmet() { return Boolean.TRUE.equals(spareHelmet); }
        public boolean smoking() { return Boolean.TRUE.equals(smokingAllowed); }
        public boolean pets() { return Boolean.TRUE.equals(petsAllowed); }
        public boolean music() { return !Boolean.FALSE.equals(musicAllowed); }
        public boolean luggage() { return !Boolean.FALSE.equals(luggageAllowed); }
        public boolean women() { return Boolean.TRUE.equals(womenOnly); }
    }

    public record CreateTripRequest(
            @NotNull UUID vehicleId,
            @NotNull @Valid CommonDtos.Location origin,
            @NotNull @Valid CommonDtos.Location destination,
            @Size(max = 5) List<@Valid Location> stops,
            @NotNull @Future Instant departureAt,
            @NotNull @Min(1) @Max(11) Short seats,
            @NotNull @DecimalMin("0.00") @DecimalMax("100000.00") @Digits(integer = 6, fraction = 2) BigDecimal pricePerSeat,
            @Size(max = 1000) String description,
            Preferences preferences,
            Boolean publish) {
    }

    /**
     * Every field is optional. Route, time and price can only change while the trip has no
     * pending or accepted bookings.
     */
    public record UpdateTripRequest(
            UUID vehicleId,
            @Valid CommonDtos.Location origin,
            @Valid CommonDtos.Location destination,
            @Size(max = 5) List<@Valid Location> stops,
            @Future Instant departureAt,
            @Min(1) @Max(11) Short seats,
            @DecimalMin("0.00") @DecimalMax("100000.00") @Digits(integer = 6, fraction = 2) BigDecimal pricePerSeat,
            @Size(max = 1000) String description,
            Preferences preferences) {
    }

    public record ReasonRequest(@Size(max = 500) String reason) {
    }

    public record StopResponse(short seq, String address, double lat, double lng) {
    }

    /**
     * {@code routeDistanceM}/{@code routeDurationS}: ROAD distance and estimated driving time from the
     * routing provider ({@code routeSource = OSRM}). With STRAIGHT_LINE the distance is geographic
     * and the duration is unknown (null).
     */
    public record TripResponse(UUID id, CommonDtos.UserSummary driver, VehicleDtos.VehicleSummary vehicle,
                               CommonDtos.Location origin, CommonDtos.Location destination, List<StopResponse> stops,
                               Instant departureAt, short seatsTotal, short seatsAvailable, BigDecimal pricePerSeat,
                               String currency, String description, Preferences preferences, Trip.Status status,
                               String cancellationReason, Integer routeDistanceM, Integer routeDurationS,
                               Trip.RouteSource routeSource, Instant estimatedArrivalAt,
                               BookingDtos.BookingResponse myBooking, Instant createdAt, UUID seriesId) {
    }

    /** Search result: the trip plus how well it matches the passenger's points. */
    public record TripMatchResponse(TripResponse trip,
                                    double pickupDistanceFromRouteM,
                                    double dropoffDistanceFromRouteM,
                                    Integer estimatedSegmentDistanceM,
                                    Integer estimatedSegmentDurationS) {
    }

    public record NearbyTripResponse(TripResponse trip, double distanceFromYouM) {
    }

    public record RouteResponse(UUID tripId, Trip.RouteSource source, List<double[]> coordinates) {
    }

    public record ParticipantResponse(UUID userId, String fullName, String phone, String role, short seats,
                                      String pickupAddress, String dropoffAddress) {
    }
}
