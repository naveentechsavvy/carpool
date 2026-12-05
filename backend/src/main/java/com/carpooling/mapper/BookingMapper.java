package com.carpooling.mapper;

import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Payment;
import com.carpooling.repository.PaymentRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class BookingMapper {

    private final UserMapper users;
    private final PaymentRepository payments;

    public BookingMapper(UserMapper users, PaymentRepository payments) {
        this.users = users;
        this.payments = payments;
    }

    public BookingDtos.BookingResponse toResponse(Booking b, UUID driverId) {
        return toResponses(List.of(b), driverId == null ? Map.of() : Map.of(b.getTripId(), driverId)).getFirst();
    }

    /** {@code driverByTrip} is used to tell whether a cancellation came from the driver. */
    public List<BookingDtos.BookingResponse> toResponses(List<Booking> bookings, Map<UUID, UUID> driverByTrip) {
        if (bookings.isEmpty()) {
            return List.of();
        }
        Map<UUID, CommonDtos.UserSummary> passengers = users.summaries(bookings.stream().map(Booking::getPassengerId).toList());
        Map<UUID, Payment.Status> paymentStatus = paymentStatuses(bookings.stream().map(Booking::getId).toList());
        return bookings.stream().map(b -> new BookingDtos.BookingResponse(
                b.getId(), b.getTripId(), passengers.get(b.getPassengerId()), b.getSeats(),
                new CommonDtos.Location(b.getPickupAddress(), b.getPickupLat(), b.getPickupLng()),
                new CommonDtos.Location(b.getDropoffAddress(), b.getDropoffLat(), b.getDropoffLng()),
                b.getPricePerSeat(), b.getTotalAmount(), "INR", b.getMessage(), b.getStatus(),
                b.getCancellationReason(),
                b.getCancelledBy() != null && b.getCancelledBy().equals(driverByTrip.get(b.getTripId())),
                paymentStatus.get(b.getId()), b.getCreatedAt(), b.getDecidedAt())).toList();
    }

    /** The most meaningful payment state per booking (a successful one wins over failed attempts). */
    private Map<UUID, Payment.Status> paymentStatuses(Collection<UUID> bookingIds) {
        Map<UUID, Payment.Status> result = new HashMap<>();
        for (Payment p : payments.findByBookingIdInOrderByCreatedAtDesc(bookingIds)) {
            Payment.Status current = result.get(p.getBookingId());
            if (current == null || rank(p.getStatus()) > rank(current)) {
                result.put(p.getBookingId(), p.getStatus());
            }
        }
        return result;
    }

    private static int rank(Payment.Status s) {
        return switch (s) {
            case FAILED -> 0;
            case CREATED -> 1;
            case PAID -> 2;
            case REFUND_PENDING -> 3;
            case REFUNDED -> 4;
        };
    }
}
