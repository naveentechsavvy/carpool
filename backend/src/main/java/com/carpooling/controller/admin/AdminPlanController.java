package com.carpooling.controller.admin;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.PlanDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.DriverPlanService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Admin: driver plan settings, subscriptions, and weekly UPI payouts. */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminPlanController {

    private final DriverPlanService service;

    public AdminPlanController(DriverPlanService service) {
        this.service = service;
    }

    @GetMapping("/plan-settings")
    public PlanDtos.PlanSettings settings() {
        return service.settings();
    }

    @PutMapping("/plan-settings")
    public PlanDtos.PlanSettings updateSettings(@CurrentUserId UUID me, @Valid @RequestBody PlanDtos.PlanSettings req) {
        return service.updateSettings(me, req);
    }

    @GetMapping("/plan-overview")
    public PlanDtos.PlanOverview overview() {
        return service.overview();
    }

    @GetMapping("/subscriptions")
    public List<PlanDtos.SubscriptionRow> subscriptions() {
        return service.subscriptions();
    }

    @PostMapping("/drivers/{driverId}/gift-subscription")
    public CommonDtos.MessageResponse gift(@CurrentUserId UUID me, @PathVariable UUID driverId,
                                           @Valid @RequestBody PlanDtos.GiftRequest req) {
        service.gift(me, driverId, req);
        return new CommonDtos.MessageResponse("Free subscription added");
    }

    @GetMapping("/payouts/due")
    public List<PlanDtos.PayoutDueRow> payoutsDue() {
        return service.payoutsDue();
    }

    @PostMapping("/payouts")
    public PlanDtos.PayoutRow pay(@CurrentUserId UUID me, @Valid @RequestBody PlanDtos.PayoutRequest req) {
        return service.pay(me, req);
    }

    @GetMapping("/payouts")
    public List<PlanDtos.PayoutRow> payouts() {
        return service.recentPayouts();
    }
}
