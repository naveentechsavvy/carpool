package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.PaymentDtos;
import com.carpooling.dto.PlanDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.DriverPlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The driver's free rides, subscription, earnings and payout details. Passengers never pay a subscription. */
@RestController
@Validated
@Tag(name = "Driver plan & earnings")
public class DriverPlanController {

    private final DriverPlanService service;

    public DriverPlanController(DriverPlanService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/driver/plan")
    @Operation(summary = "Free rides left, subscription status, commission and earnings totals")
    public PlanDtos.DriverPlanResponse plan(@CurrentUserId UUID me) {
        return service.plan(me);
    }

    @PostMapping("/api/v1/driver/subscription/order")
    @Operation(summary = "Start a Razorpay checkout for a monthly or yearly plan (prepaid, no auto-debit)")
    public PaymentDtos.CheckoutOrderResponse subscribe(@CurrentUserId UUID me,
                                                       @Valid @RequestBody PlanDtos.SubscribeRequest req) {
        return service.subscribe(me, req.plan());
    }

    @PostMapping("/api/v1/driver/subscription/verify")
    @Operation(summary = "Verify the Razorpay signature and activate the plan")
    public PlanDtos.DriverPlanResponse verify(@CurrentUserId UUID me,
                                              @Valid @RequestBody PaymentDtos.VerifyPaymentRequest req) {
        return service.verify(me, req);
    }

    @GetMapping("/api/v1/driver/earnings")
    public CommonDtos.PageResponse<PlanDtos.EarningResponse> earnings(@CurrentUserId UUID me,
                                                                      @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.earnings(me, page, size);
    }

    @PutMapping("/api/v1/driver/payout-details")
    @Operation(summary = "Save the UPI ID where the platform sends the driver's money")
    public PlanDtos.DriverPlanResponse payoutDetails(@CurrentUserId UUID me,
                                                     @Valid @RequestBody PlanDtos.PayoutDetailsRequest req) {
        service.savePayoutDetails(me, req);
        return service.plan(me);
    }
}
