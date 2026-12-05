package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.RideRequestDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.RideRequestService;
import io.swagger.v3.oas.annotations.Operation;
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
@Tag(name = "Ride requests & invites")
public class RideRequestController {

    private final RideRequestService service;

    public RideRequestController(RideRequestService service) {
        this.service = service;
    }

    // ---- passenger

    @PostMapping("/api/v1/ride-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Post a 'ride needed' (departure window of up to 3 hours)")
    public RideRequestDtos.RideRequestResponse create(@CurrentUserId UUID me,
                                                      @Valid @RequestBody RideRequestDtos.CreateRideRequest req) {
        return service.create(me, req);
    }

    @GetMapping("/api/v1/ride-requests/mine")
    public List<RideRequestDtos.RideRequestResponse> mine(@CurrentUserId UUID me) {
        return service.mine(me);
    }

    @DeleteMapping("/api/v1/ride-requests/{id}")
    public CommonDtos.MessageResponse cancel(@CurrentUserId UUID me, @PathVariable UUID id) {
        service.cancel(me, id);
        return new CommonDtos.MessageResponse("Ride request cancelled");
    }

    @GetMapping("/api/v1/ride-requests/{id}/matching-trips")
    @Operation(summary = "Published trips that fit this request")
    public List<TripDtos.TripMatchResponse> matchingTrips(@CurrentUserId UUID me, @PathVariable UUID id) {
        return service.matchingTrips(me, id);
    }

    @PostMapping("/api/v1/invites/{inviteId}/accept")
    @Operation(summary = "Accept a driver's invite: books the seat straight away")
    public RideRequestDtos.AcceptInviteResponse accept(@CurrentUserId UUID me, @PathVariable UUID inviteId) {
        return service.acceptInvite(me, inviteId);
    }

    @PostMapping("/api/v1/invites/{inviteId}/decline")
    public CommonDtos.MessageResponse decline(@CurrentUserId UUID me, @PathVariable UUID inviteId) {
        service.declineInvite(me, inviteId);
        return new CommonDtos.MessageResponse("Invite declined");
    }

    // ---- driver

    @GetMapping("/api/v1/trips/{tripId}/matching-passengers")
    @Operation(summary = "Passengers going your way whose time window fits this trip")
    public List<RideRequestDtos.RequestMatchResponse> matchingPassengers(@CurrentUserId UUID me,
                                                                         @PathVariable UUID tripId) {
        return service.matchingPassengers(me, tripId);
    }

    @PostMapping("/api/v1/trips/{tripId}/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public CommonDtos.MessageResponse invite(@CurrentUserId UUID me, @PathVariable UUID tripId,
                                             @Valid @RequestBody RideRequestDtos.InviteRequest req) {
        service.invite(me, tripId, req);
        return new CommonDtos.MessageResponse("Invite sent");
    }
}
