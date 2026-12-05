package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.OfferDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.OfferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Tag(name = "Offers")
public class OfferController {

    private final OfferService service;

    public OfferController(OfferService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/offers")
    @Operation(summary = "Offers I can use, and how much I have saved with offers")
    public OfferDtos.OffersResponse offers(@CurrentUserId UUID me) {
        return service.offers(me);
    }

    @PostMapping("/api/v1/offers/check")
    @Operation(summary = "Look up a code (including codes not listed in the app)")
    public OfferDtos.OfferResponse check(@CurrentUserId UUID me, @Valid @RequestBody OfferDtos.CodeRequest req) {
        return service.check(me, req.code());
    }

    @GetMapping("/api/v1/bookings/{bookingId}/offer")
    @Operation(summary = "The offer applied to my booking (204 when none)")
    public ResponseEntity<OfferDtos.AppliedOfferResponse> applied(@CurrentUserId UUID me, @PathVariable UUID bookingId) {
        OfferDtos.AppliedOfferResponse r = service.applied(me, bookingId);
        return r == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(r);
    }

    @PostMapping("/api/v1/bookings/{bookingId}/offer")
    @Operation(summary = "Apply a code to my accepted, unpaid booking")
    public OfferDtos.AppliedOfferResponse apply(@CurrentUserId UUID me, @PathVariable UUID bookingId,
                                                @Valid @RequestBody OfferDtos.CodeRequest req) {
        return service.apply(me, bookingId, req.code());
    }

    @DeleteMapping("/api/v1/bookings/{bookingId}/offer")
    @Operation(summary = "Remove the code from my booking")
    public CommonDtos.MessageResponse remove(@CurrentUserId UUID me, @PathVariable UUID bookingId) {
        service.remove(me, bookingId);
        return new CommonDtos.MessageResponse("Offer removed");
    }
}
