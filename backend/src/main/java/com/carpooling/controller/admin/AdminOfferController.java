package com.carpooling.controller.admin;

import com.carpooling.dto.OfferDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.OfferService;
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

/** Admin: create and manage offers (promo codes). */
@RestController
@RequestMapping("/api/v1/admin/offers")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminOfferController {

    private final OfferService service;

    public AdminOfferController(OfferService service) {
        this.service = service;
    }

    @GetMapping
    public List<OfferDtos.PromoRow> list() {
        return service.adminList();
    }

    @PostMapping
    public OfferDtos.PromoRow create(@CurrentUserId UUID me, @Valid @RequestBody OfferDtos.PromoRequest req) {
        return service.create(me, req);
    }

    @PutMapping("/{id}")
    public OfferDtos.PromoRow update(@CurrentUserId UUID me, @PathVariable UUID id,
                                     @Valid @RequestBody OfferDtos.PromoRequest req) {
        return service.update(me, id, req);
    }

    @PostMapping("/{id}/active")
    public OfferDtos.PromoRow setActive(@CurrentUserId UUID me, @PathVariable UUID id,
                                        @Valid @RequestBody OfferDtos.ActiveRequest req) {
        return service.setActive(me, id, req.active());
    }
}
