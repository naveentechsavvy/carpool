package com.carpooling.dto;

import com.carpooling.entity.Booking;
import com.carpooling.entity.Payment;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class BookingDtos {

    private BookingDtos() {
    }

    /** Pickup and drop-off default to the trip's start and end when omitted. */
    public record BookingRequest(
            @NotNull @Min(1) @Max(11) Short seats,
            @Valid CommonDtos.Location pickup,
            @Valid CommonDtos.Location dropoff,
            @Size(max = 500) String message) {
    }

    public record BookingResponse(UUID id, UUID tripId, CommonDtos.UserSummary passenger, short seats,
                                  CommonDtos.Location pickup, CommonDtos.Location dropoff,
                                  BigDecimal pricePerSeat, BigDecimal totalAmount, String currency, String message,
                                  Booking.Status status, String cancellationReason, boolean cancelledByDriver,
                                  Payment.Status paymentStatus, Instant createdAt, Instant decidedAt) {
    }

    /** A passenger's booking together with the trip it belongs to. */
    /**
     * {@code pickupCode}: bike rides only, shown to the passenger (never the rider) once the seat is accepted.
     * {@code plateConfirmed}: the passenger tapped "Plate matches".
     */
    public record MyBookingResponse(BookingResponse booking, TripDtos.TripResponse trip, boolean canReview,
                                    String pickupCode, boolean plateConfirmed) {
        public MyBookingResponse(BookingResponse booking, TripDtos.TripResponse trip, boolean canReview) {
            this(booking, trip, canReview, null, false);
        }
    }

    public record CancelResult(BookingResponse booking, BigDecimal refundAmount, String refundStatus) {
    }

    public record ReviewRequest(@NotNull @Min(1) @Max(5) Short rating, @Size(max = 1000) String comment) {
    }
}
