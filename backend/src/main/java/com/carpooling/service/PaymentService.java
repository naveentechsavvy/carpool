package com.carpooling.service;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.PaymentDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Payment;
import com.carpooling.entity.Trip;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.RazorpayClient;
import com.carpooling.mapper.TripMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.PaymentRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Razorpay (test mode) payments for accepted bookings.
 * <ul>
 *   <li>The amount always comes from the booking in our database, never from the app.</li>
 *   <li>A payment becomes PAID only after the backend verifies Razorpay's HMAC signature
 *       (checkout callback) or a signed webhook. The app's word alone is never trusted.</li>
 *   <li>No card numbers, CVV or other payment credentials ever reach this server.</li>
 * </ul>
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final List<Payment.Status> SETTLED = List.of(Payment.Status.PAID, Payment.Status.REFUND_PENDING,
            Payment.Status.REFUNDED);

    public record RefundOutcome(BigDecimal amount, String status) {
    }

    public record RefundRequested(UUID paymentId) {
    }

    private final PaymentRepository payments;
    private final BookingRepository bookings;
    private final TripRepository trips;
    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final RazorpayClient razorpay;
    private final NotificationService notifications;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final org.springframework.beans.factory.ObjectProvider<DriverPlanService> driverPlans;
    private final OfferService offers;

    public PaymentService(PaymentRepository payments, BookingRepository bookings, TripRepository trips,
                          UserRepository users, UserProfileRepository profiles, RazorpayClient razorpay,
                          NotificationService notifications, AuditService audit, ApplicationEventPublisher events,
                          TransactionTemplate tx, JsonMapper json,
                          org.springframework.beans.factory.ObjectProvider<DriverPlanService> driverPlans,
                          OfferService offers) {
        this.driverPlans = driverPlans;
        this.offers = offers;
        this.payments = payments;
        this.bookings = bookings;
        this.trips = trips;
        this.users = users;
        this.profiles = profiles;
        this.razorpay = razorpay;
        this.notifications = notifications;
        this.audit = audit;
        this.events = events;
        this.tx = tx;
        this.json = json;
    }

    public boolean enabled() {
        return razorpay.isEnabled();
    }

    /** Creates (or reuses) a Razorpay order for the booking's amount. */
    public PaymentDtos.CheckoutOrderResponse createOrder(UUID passengerId, UUID bookingId) {
        Booking booking = bookings.findById(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!booking.getPassengerId().equals(passengerId)) {
            throw ApiException.notFound("Booking");
        }
        if (booking.getStatus() != Booking.Status.ACCEPTED) {
            throw ApiException.conflict("BOOKING_NOT_ACCEPTED", "You can pay once the driver has accepted your booking");
        }
        if (booking.getTotalAmount().signum() <= 0) {
            throw ApiException.badRequest("NOTHING_TO_PAY", "This ride is free");
        }
        if (payments.findFirstByBookingIdAndStatusIn(bookingId, SETTLED).isPresent()) {
            throw ApiException.conflict("ALREADY_PAID", "This booking is already paid");
        }
        Trip trip = trips.findById(booking.getTripId()).orElseThrow(() -> ApiException.notFound("Trip"));
        User user = users.findById(passengerId).orElseThrow(() -> ApiException.notFound("User"));

        // An applied offer lowers what is charged; the platform covers the difference.
        OfferService.PaymentQuote quote = offers.quote(booking);
        Payment payment = payments.findByBookingIdOrderByCreatedAtDesc(bookingId).stream()
                .filter(p -> p.getStatus() == Payment.Status.CREATED && p.getAmount().compareTo(quote.payable()) == 0
                             && p.getDiscountAmount().compareTo(quote.discount()) == 0)
                .findFirst()
                .orElse(null);
        if (payment == null) {
            long paise = toPaise(quote.payable());
            RazorpayClient.Order order = razorpay.createOrder(paise, "INR",
                    "bk_" + bookingId.toString().substring(0, 30),
                    Map.of("booking_id", bookingId.toString(), "trip_id", trip.getId().toString()));
            payment = tx.execute(s -> payments.save(new Payment(bookingId, passengerId, quote.payable(), quote.discount(),
                    "INR", order.id())));
        }
        return new PaymentDtos.CheckoutOrderResponse(payment.getId(), payment.getProviderOrderId(), razorpay.keyId(),
                toPaise(payment.getAmount()), payment.getCurrency(), "Carpooling App",
                "Ride " + TripMapper.title(trip), user.getPhone(), user.getEmail());
    }

    /** Called by the app after Razorpay Checkout succeeds. The signature is checked here. */
    @Transactional
    public PaymentDtos.PaymentResponse verify(UUID passengerId, PaymentDtos.VerifyPaymentRequest req) {
        Payment p = payments.findByProviderOrderId(req.razorpayOrderId())
                .orElseThrow(() -> ApiException.notFound("Payment"));
        if (!p.getPayerId().equals(passengerId)) {
            throw ApiException.notFound("Payment");
        }
        if (!razorpay.verifyPaymentSignature(req.razorpayOrderId(), req.razorpayPaymentId(), req.razorpaySignature())) {
            log.warn("Invalid Razorpay signature for order {}", req.razorpayOrderId());
            throw ApiException.badRequest("INVALID_SIGNATURE", "Payment could not be verified");
        }
        markPaid(p, req.razorpayPaymentId());
        return toResponse(p);
    }

    /** The app reports a failed/cancelled checkout. Harmless: it can only move CREATED to FAILED. */
    @Transactional
    public void markFailed(UUID passengerId, PaymentDtos.PaymentFailedRequest req) {
        payments.findByProviderOrderId(req.razorpayOrderId())
                .filter(p -> p.getPayerId().equals(passengerId) && p.getStatus() == Payment.Status.CREATED)
                .ifPresent(p -> {
                    p.setStatus(Payment.Status.FAILED);
                    p.setFailureReason(req.reason() == null ? "Checkout failed or was cancelled" : req.reason());
                });
    }

    /** Razorpay webhook: the source of truth when the app closes before calling verify. */
    @Transactional
    public void handleWebhook(String rawBody, String signature) {
        if (!razorpay.verifyWebhookSignature(rawBody, signature)) {
            throw ApiException.badRequest("INVALID_SIGNATURE", "Invalid webhook signature");
        }
        JsonNode root = json.readTree(rawBody);
        String event = root.path("event").asString();
        JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
        switch (event) {
            case "payment.captured", "order.paid" -> {
                String orderId = paymentEntity.path("order_id").asString();
                String paymentId = paymentEntity.path("id").asString();
                payments.findByProviderOrderId(orderId).ifPresentOrElse(p -> markPaid(p, paymentId),
                        () -> driverPlans.ifAvailable(d -> d.activateOrder(orderId, paymentId)));
            }
            case "payment.failed" -> payments.findByProviderOrderId(paymentEntity.path("order_id").asString())
                    .filter(p -> p.getStatus() == Payment.Status.CREATED)
                    .ifPresent(p -> {
                        p.setStatus(Payment.Status.FAILED);
                        p.setFailureReason(truncate(paymentEntity.path("error_description").asString("Payment failed")));
                    });
            case "refund.processed" -> {
                JsonNode refund = root.path("payload").path("refund").path("entity");
                payments.findByProviderPaymentId(refund.path("payment_id").asString())
                        .ifPresent(p -> markRefunded(p, refund.path("id").asString()));
            }
            default -> log.debug("Ignoring Razorpay webhook event {}", event);
        }
    }

    /**
     * Schedules a refund of {@code percent}% of what was paid for the booking. Runs inside the caller's
     * transaction (booking cancellation); the Razorpay call happens after commit.
     */
    @Transactional
    public RefundOutcome requestRefund(UUID bookingId, int percent) {
        Optional<Payment> paid = payments.findFirstByBookingIdAndStatusIn(bookingId, List.of(Payment.Status.PAID));
        if (paid.isEmpty()) {
            return new RefundOutcome(BigDecimal.ZERO, "NOT_PAID");
        }
        Payment p = paid.get();
        BigDecimal amount = p.getAmount().multiply(BigDecimal.valueOf(Math.max(0, Math.min(100, percent))))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            return new RefundOutcome(BigDecimal.ZERO, "NO_REFUND");
        }
        p.setStatus(Payment.Status.REFUND_PENDING);
        p.setRefundAmount(amount);
        p.setFailureReason(null);
        events.publishEvent(new RefundRequested(p.getId()));
        return new RefundOutcome(amount, "REFUND_PENDING");
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRefundRequested(RefundRequested event) {
        processRefund(event.paymentId());
    }

    /** Sends the refund to Razorpay. Also used by admins to retry a failed refund. */
    public void processRefund(UUID paymentId) {
        Payment p = payments.findById(paymentId).orElse(null);
        if (p == null || p.getStatus() != Payment.Status.REFUND_PENDING || p.getRefundId() != null) {
            return;
        }
        try {
            RazorpayClient.Refund refund = razorpay.refund(p.getProviderPaymentId(), toPaise(p.getRefundAmount()),
                    "rf_" + p.getId().toString().substring(0, 30));
            tx.executeWithoutResult(s -> payments.findById(paymentId).ifPresent(fresh -> {
                fresh.setRefundId(refund.id());
                if ("processed".equalsIgnoreCase(refund.status())) {
                    markRefunded(fresh, refund.id());
                }
            }));
        } catch (ApiException e) {
            log.error("Refund for payment {} failed: {}", paymentId, e.getMessage());
            tx.executeWithoutResult(s -> payments.findById(paymentId)
                    .ifPresent(fresh -> fresh.setFailureReason("Refund failed: " + e.getMessage())));
        }
    }

    @Transactional
    public void retryRefund(UUID adminId, UUID paymentId) {
        Payment p = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment"));
        if (p.getStatus() != Payment.Status.REFUND_PENDING) {
            throw ApiException.conflict("NOT_REFUND_PENDING", "This payment has no pending refund");
        }
        p.setRefundId(null);
        audit.record(adminId, "REFUND_RETRIED", "PAYMENT", paymentId, null);
        events.publishEvent(new RefundRequested(paymentId));
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<PaymentDtos.PaymentResponse> history(UUID userId, int page, int size) {
        return CommonDtos.PageResponse.of(payments.findByPayerIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size)),
                this::toResponse);
    }

    private void markPaid(Payment p, String providerPaymentId) {
        if (p.getStatus() != Payment.Status.CREATED && p.getStatus() != Payment.Status.FAILED) {
            return; // already processed (verify and webhook can both arrive)
        }
        p.setStatus(Payment.Status.PAID);
        p.setProviderPaymentId(providerPaymentId);
        p.setPaidAt(Instant.now());
        p.setFailureReason(null);
        if (p.getDiscountAmount().signum() > 0) {
            offers.markUsed(p.getBookingId(), p.getId());
        }
        Booking booking = bookings.findById(p.getBookingId()).orElse(null);
        if (booking == null) {
            return;
        }
        Trip trip = trips.findById(booking.getTripId()).orElse(null);
        String passengerName = profiles.findById(booking.getPassengerId()).map(UserProfile::getFullName).orElse("A passenger");
        Map<String, String> data = Map.of("bookingId", booking.getId().toString(), "tripId", booking.getTripId().toString());
        notifications.notify(p.getPayerId(), NotificationService.PAYMENT_RECEIVED, "Payment successful",
                "Your payment of ₹" + p.getAmount() + " is confirmed.", data);
        if (trip != null) {
            notifications.notify(trip.getDriverId(), NotificationService.PAYMENT_RECEIVED, "Passenger paid",
                    passengerName + " paid ₹" + p.getAmount() + " for " + TripMapper.title(trip) + ".", data);
        }
    }

    private void markRefunded(Payment p, String refundId) {
        if (p.getStatus() == Payment.Status.REFUNDED) {
            return;
        }
        p.setStatus(Payment.Status.REFUNDED);
        p.setRefundId(refundId);
        p.setRefundedAt(Instant.now());
        p.setFailureReason(null);
        notifications.notify(p.getPayerId(), NotificationService.PAYMENT_REFUNDED, "Refund processed",
                "₹" + p.getRefundAmount() + " has been refunded to your original payment method.",
                Map.of("bookingId", p.getBookingId().toString()));
    }

    public PaymentDtos.PaymentResponse toResponse(Payment p) {
        UUID tripId = bookings.findById(p.getBookingId()).map(Booking::getTripId).orElse(null);
        return new PaymentDtos.PaymentResponse(p.getId(), p.getBookingId(), tripId, p.getAmount(), p.getCurrency(),
                p.getStatus(), p.getProviderOrderId(), p.getProviderPaymentId(), p.getFailureReason(),
                p.getRefundAmount(), p.getPaidAt(), p.getRefundedAt(), p.getCreatedAt(), p.getDiscountAmount());
    }

    static long toPaise(BigDecimal rupees) {
        return rupees.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static String truncate(String s) {
        return s == null ? null : (s.length() > 500 ? s.substring(0, 500) : s);
    }
}
