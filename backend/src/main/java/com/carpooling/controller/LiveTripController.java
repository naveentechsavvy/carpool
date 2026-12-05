package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.LiveTripService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.util.UUID;

@RestController
@Tag(name = "Live trip & sharing")
public class LiveTripController {

    public record LocationUpdate(@NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
                                 @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng) {
    }

    public record ShareResponse(String url) {
    }

    private final LiveTripService live;

    public LiveTripController(LiveTripService live) {
        this.live = live;
    }

    @PostMapping("/api/v1/trips/{tripId}/location")
    @Operation(summary = "Driver: report the car's current position while the trip is in progress")
    public CommonDtos.MessageResponse update(@CurrentUserId UUID me, @PathVariable UUID tripId,
                                             @Valid @RequestBody LocationUpdate req) {
        live.updateLocation(me, tripId, req.lat(), req.lng());
        return new CommonDtos.MessageResponse("ok");
    }

    @GetMapping("/api/v1/trips/{tripId}/location")
    public ResponseEntity<LiveTripService.LiveLocation> location(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        LiveTripService.LiveLocation l = live.location(me, tripId);
        return l == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(l);
    }

    @PostMapping("/api/v1/trips/{tripId}/share")
    @Operation(summary = "Create a live-trip link for family (works in any browser, no app needed)")
    public ShareResponse share(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        String token = live.share(me, tripId);
        return new ShareResponse(ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/share/").path(token).toUriString());
    }

    @DeleteMapping("/api/v1/trips/{tripId}/share")
    public CommonDtos.MessageResponse stopSharing(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        live.stopSharing(me, tripId);
        return new CommonDtos.MessageResponse("Sharing stopped");
    }

    // ---- public (anyone with the link)

    @GetMapping("/api/v1/public/share/{token}")
    public ResponseEntity<LiveTripService.PublicView> publicView(@PathVariable String token, HttpServletRequest http) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(live.publicView(token, http.getRemoteAddr()));
    }

    /** The page family members open: a small map that follows the car. */
    @GetMapping(value = "/share/{token}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> page(@PathVariable String token) throws IOException {
        byte[] html = new ClassPathResource("share.html").getContentAsByteArray();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .contentType(MediaType.TEXT_HTML).body(html);
    }
}
