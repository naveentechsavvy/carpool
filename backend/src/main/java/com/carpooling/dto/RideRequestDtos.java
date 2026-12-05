package com.carpooling.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Passenger "ride needed" posts and driver invites. */
public final class RideRequestDtos {

    private RideRequestDtos() {
    }

    public record CreateRideRequest(
            @NotNull @Valid CommonDtos.Location origin,
            @NotNull @Valid CommonDtos.Location destination,
            @NotNull Instant earliestDeparture,
            @NotNull Instant latestDeparture,
            @Min(1) @Max(6) int seats,
            Boolean womenOnly,
            @Size(max = 300) String note) {
    }

    /**
     * The passenger's own request. {@code status}: ACTIVE, MATCHED, CANCELLED, or EXPIRED once the
     * window has passed. {@code matchingTrips}: published trips that fit right now.
     */
    public record RideRequestResponse(UUID id, CommonDtos.Location origin, CommonDtos.Location destination,
                                      Instant earliestDeparture, Instant latestDeparture, int seats,
                                      boolean womenOnly, String note, String status, UUID bookingId,
                                      Instant createdAt, int matchingTrips, List<InviteResponse> invites) {
    }

    /** An invite as the passenger sees it: which trip, which driver, the estimated pickup. */
    public record InviteResponse(UUID id, UUID rideRequestId, String status, String message, UUID bookingId,
                                 Instant createdAt, TripDtos.TripResponse trip) {
    }

    /**
     * A passenger whose request fits the driver's trip. Privacy: first name, photo and rating only,
     * and the pickup/drop-off AREA, not the exact address (shared after she accepts).
     */
    public record RequestMatchResponse(UUID requestId, CommonDtos.UserSummary passenger, String pickupArea,
                                       String dropoffArea, double pickupDistanceFromRouteM,
                                       double dropoffDistanceFromRouteM, Instant earliestDeparture,
                                       Instant latestDeparture, Instant estimatedPickupAt, int seats, String note,
                                       String inviteStatus) {
    }

    public record InviteRequest(@NotNull UUID rideRequestId, @Size(max = 300) String message) {
    }

    public record AcceptInviteResponse(UUID bookingId, UUID tripId) {
    }
}
