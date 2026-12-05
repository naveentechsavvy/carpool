package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.SafetyDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.SafetyService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Safety")
public class SafetyController {

    private final SafetyService safety;

    public SafetyController(SafetyService safety) {
        this.safety = safety;
    }

    @PostMapping("/api/v1/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public SafetyDtos.ReportResponse report(@CurrentUserId UUID me, @Valid @RequestBody SafetyDtos.ReportRequest req) {
        return safety.report(me, req);
    }

    @GetMapping("/api/v1/reports/mine")
    public List<SafetyDtos.ReportResponse> myReports(@CurrentUserId UUID me) {
        return safety.myReports(me);
    }

    @PostMapping("/api/v1/blocks/{userId}")
    public CommonDtos.MessageResponse block(@CurrentUserId UUID me, @PathVariable UUID userId) {
        safety.block(me, userId);
        return new CommonDtos.MessageResponse("User blocked");
    }

    @DeleteMapping("/api/v1/blocks/{userId}")
    public CommonDtos.MessageResponse unblock(@CurrentUserId UUID me, @PathVariable UUID userId) {
        safety.unblock(me, userId);
        return new CommonDtos.MessageResponse("User unblocked");
    }

    @GetMapping("/api/v1/blocks")
    public List<SafetyDtos.BlockedUserResponse> blocked(@CurrentUserId UUID me) {
        return safety.blocked(me);
    }

    @PostMapping("/api/v1/sos")
    @ResponseStatus(HttpStatus.CREATED)
    public SafetyDtos.SosResponse sos(@CurrentUserId UUID me, @Valid @RequestBody SafetyDtos.SosRequest req) {
        return safety.sos(me, req);
    }
}
