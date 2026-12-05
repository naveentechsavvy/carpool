package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.PaymentDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.PaymentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Tag(name = "Payments (Razorpay test mode)")
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @PostMapping("/api/v1/payments/verify")
    public PaymentDtos.PaymentResponse verify(@CurrentUserId UUID me, @Valid @RequestBody PaymentDtos.VerifyPaymentRequest req) {
        return payments.verify(me, req);
    }

    @PostMapping("/api/v1/payments/failed")
    public CommonDtos.MessageResponse failed(@CurrentUserId UUID me, @Valid @RequestBody PaymentDtos.PaymentFailedRequest req) {
        payments.markFailed(me, req);
        return new CommonDtos.MessageResponse("Recorded");
    }

    @GetMapping("/api/v1/payments/mine")
    public CommonDtos.PageResponse<PaymentDtos.PaymentResponse> history(@CurrentUserId UUID me,
                                                                        @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return payments.history(me, page, size);
    }

    /** Razorpay calls this. Authenticated by the X-Razorpay-Signature HMAC over the raw body. */
    @PostMapping("/api/v1/webhooks/razorpay")
    public CommonDtos.MessageResponse webhook(@RequestBody String rawBody,
                                              @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        payments.handleWebhook(rawBody, signature);
        return new CommonDtos.MessageResponse("ok");
    }
}
