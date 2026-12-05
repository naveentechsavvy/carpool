package com.carpooling.controller;

import com.carpooling.dto.ReferralDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.ReferralService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Tag(name = "Refer friends")
public class ReferralController {

    private final ReferralService service;

    public ReferralController(ReferralService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/me/referrals")
    @Operation(summary = "My share code, friends I invited, and the extra free rides earned")
    public ReferralDtos.ReferralSummary summary(@CurrentUserId UUID me) {
        return service.summary(me);
    }

    @PostMapping("/api/v1/me/referrals/apply")
    @Operation(summary = "Enter a friend's code (only before your first completed ride)")
    public ReferralDtos.ReferralSummary apply(@CurrentUserId UUID me, @Valid @RequestBody ReferralDtos.ApplyCodeRequest req) {
        return service.apply(me, req.code());
    }
}
