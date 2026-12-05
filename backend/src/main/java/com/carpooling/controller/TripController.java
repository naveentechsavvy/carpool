package com.carpooling.controller;

import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.BookingService;
import com.carpooling.service.SearchService;
import com.carpooling.service.TripService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Trips & search")
public class TripController {

    private final TripService trips;
    private final SearchService search;
    private final BookingService bookings;

    public TripController(TripService trips, SearchService search, BookingService bookings) {
        this.trips = trips;
        this.search = search;
        this.bookings = bookings;
    }

    // ---- driver side

    @PostMapping("/api/v1/trips")
    @ResponseStatus(HttpStatus.CREATED)
    public TripDtos.TripResponse create(@CurrentUserId UUID me, @Valid @RequestBody TripDtos.CreateTripRequest req) {
        return trips.create(me, req);
    }

    @PutMapping("/api/v1/trips/{tripId}")
    public TripDtos.TripResponse update(@CurrentUserId UUID me, @PathVariable UUID tripId,
                                        @Valid @RequestBody TripDtos.UpdateTripRequest req) {
        return trips.update(me, tripId, req);
    }

    @PostMapping("/api/v1/trips/{tripId}/publish")
    public TripDtos.TripResponse publish(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        return trips.publish(me, tripId);
    }

    @PostMapping("/api/v1/trips/{tripId}/cancel")
    public TripDtos.TripResponse cancel(@CurrentUserId UUID me, @PathVariable UUID tripId,
                                        @Valid @RequestBody(required = false) TripDtos.ReasonRequest req) {
        return trips.cancel(me, tripId, req == null ? null : req.reason());
    }

    @PostMapping("/api/v1/trips/{tripId}/start")
    public TripDtos.TripResponse start(@CurrentUserId UUID me, @PathVariable UUID tripId,
                                       @RequestBody(required = false) TripDtos.StartTripRequest req) {
        return trips.start(me, tripId, req == null ? null : req.pickupCode());
    }

    @PostMapping("/api/v1/trips/{tripId}/complete")
    public TripDtos.TripResponse complete(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        return trips.complete(me, tripId);
    }

    @GetMapping("/api/v1/trips/mine")
    @Operation(summary = "Driver's upcoming trips (draft, published, in progress)")
    public List<TripDtos.TripResponse> myUpcoming(@CurrentUserId UUID me) {
        return trips.upcomingForDriver(me);
    }

    @GetMapping("/api/v1/trips/mine/history")
    @Operation(summary = "All of the driver's trips, newest first")
    public CommonDtos.PageResponse<TripDtos.TripResponse> myHistory(@CurrentUserId UUID me,
                                                                    @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return trips.historyForDriver(me, page, size);
    }

    @GetMapping("/api/v1/trips/{tripId}/bookings")
    @Operation(summary = "Seat requests for one of my trips (driver only)")
    public List<BookingDtos.BookingResponse> tripBookings(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        return bookings.forTrip(me, tripId);
    }

    // ---- everyone

    @GetMapping("/api/v1/trips/{tripId}")
    public TripDtos.TripResponse get(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        return trips.get(me, tripId);
    }

    @GetMapping("/api/v1/trips/{tripId}/route")
    @Operation(summary = "Route line for drawing on a map ([lat, lng] pairs)")
    public TripDtos.RouteResponse route(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        return trips.route(me, tripId);
    }

    @GetMapping("/api/v1/trips/{tripId}/participants")
    @Operation(summary = "Driver and confirmed passengers with phone numbers (participants only)")
    public List<TripDtos.ParticipantResponse> participants(@CurrentUserId UUID me, @PathVariable UUID tripId) {
        return trips.participants(me, tripId);
    }

    @GetMapping("/api/v1/trips/search")
    @Operation(summary = "Trips whose route passes near both points, in the right direction (PostGIS)")
    public CommonDtos.PageResponse<TripDtos.TripMatchResponse> search(
            @CurrentUserId UUID me,
            @RequestParam @DecimalMin("-90") @DecimalMax("90") double pickupLat,
            @RequestParam @DecimalMin("-180") @DecimalMax("180") double pickupLng,
            @RequestParam @DecimalMin("-90") @DecimalMax("90") double dropLat,
            @RequestParam @DecimalMin("-180") @DecimalMax("180") double dropLng,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "Asia/Kolkata") String timezone,
            @RequestParam(defaultValue = "1") @Min(1) @Max(11) int seats,
            @RequestParam(required = false) Integer radiusM,
            @RequestParam(defaultValue = "false") boolean womenOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size,
            @RequestParam(required = false) @Size(max = 300) String pickupAddress,
            @RequestParam(required = false) @Size(max = 300) String dropAddress,
            @RequestParam(required = false) @Size(max = 8) String vehicle,
            @RequestParam(defaultValue = "false") boolean helmet) {
        return search.search(me, new SearchService.SearchQuery(pickupLat, pickupLng, dropLat, dropLng, date, timezone,
                seats, radiusM, womenOnly, page, size, pickupAddress, dropAddress, vehicle, helmet));
    }

    @GetMapping("/api/v1/trips/nearby")
    @Operation(summary = "Published trips starting near a point in the next few hours")
    public List<TripDtos.NearbyTripResponse> nearby(@CurrentUserId UUID me,
                                                    @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
                                                    @RequestParam @DecimalMin("-180") @DecimalMax("180") double lng,
                                                    @RequestParam(required = false) Integer radiusM,
                                                    @RequestParam(defaultValue = "24") int hours,
                                                    @RequestParam(defaultValue = "false") boolean womenOnly) {
        return search.nearby(me, lat, lng, radiusM, hours, womenOnly);
    }
}
