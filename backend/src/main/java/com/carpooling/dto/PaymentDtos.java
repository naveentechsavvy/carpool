package com.carpooling.dto;

import com.carpooling.entity.Payment;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** Everything the app needs to open Razorpay Checkout. The amount comes from the server. */
    public record CheckoutOrderResponse(UUID paymentId, String razorpayOrderId, String razorpayKeyId,
                                        long amountPaise, String currency, String name, String description,
                                        String prefillPhone, String prefillEmail) {
    }

    public record VerifyPaymentRequest(@NotBlank @Size(max = 64) String razorpayOrderId,
                                       @NotBlank @Size(max = 64) String razorpayPaymentId,
                                       @NotBlank @Size(max = 256) String razorpaySignature) {
    }

    public record PaymentFailedRequest(@NotBlank @Size(max = 64) String razorpayOrderId,
                                       @Size(max = 500) String reason) {
    }

    public record PaymentResponse(UUID id, UUID bookingId, UUID tripId, BigDecimal amount, String currency,
                                  Payment.Status status, String providerOrderId, String providerPaymentId,
                                  String failureReason, BigDecimal refundAmount, Instant paidAt,
                                  Instant refundedAt, Instant createdAt, BigDecimal discountAmount) {
    }
}
