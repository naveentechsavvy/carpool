package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.SeriesDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.SavedRouteService;
import com.carpooling.service.TripSeriesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Repeat rides & saved routes")
public class RepeatAndSavedRouteController {

    private final TripSeriesService series;
    private final SavedRouteService savedRoutes;

    public RepeatAndSavedRouteController(TripSeriesService series, SavedRouteService savedRoutes) {
        this.series = series;
        this.savedRoutes = savedRoutes;
    }

    // ---- driver: repeat rides

    @PostMapping("/api/v1/trip-series")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Offer the same ride on chosen weekdays; each day is created a week ahead")
    public SeriesDtos.SeriesResponse createSeries(@CurrentUserId UUID me, @Valid @RequestBody SeriesDtos.CreateSeriesRequest req) {
        return series.create(me, req);
    }

    @GetMapping("/api/v1/trip-series/mine")
    public List<SeriesDtos.SeriesResponse> mySeries(@CurrentUserId UUID me) {
        return series.mine(me);
    }

    @PostMapping("/api/v1/trip-series/{id}/stop")
    @Operation(summary = "Stop a repeat ride; cancelUnbooked also cancels upcoming days nobody booked")
    public SeriesDtos.SeriesResponse stopSeries(@CurrentUserId UUID me, @PathVariable UUID id,
                                                @RequestParam(defaultValue = "true") boolean cancelUnbooked) {
        return series.stop(me, id, cancelUnbooked);
    }

    // ---- passenger: saved routes (auto request)

    @PostMapping("/api/v1/saved-routes")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Save a regular journey; seats are requested automatically on matching rides")
    public SeriesDtos.SavedRouteResponse createRoute(@CurrentUserId UUID me,
                                                     @Valid @RequestBody SeriesDtos.CreateSavedRouteRequest req) {
        return savedRoutes.create(me, req);
    }

    @GetMapping("/api/v1/saved-routes/mine")
    public List<SeriesDtos.SavedRouteResponse> myRoutes(@CurrentUserId UUID me) {
        return savedRoutes.mine(me);
    }

    @PatchMapping("/api/v1/saved-routes/{id}")
    public SeriesDtos.SavedRouteResponse updateRoute(@CurrentUserId UUID me, @PathVariable UUID id,
                                                     @RequestBody SeriesDtos.UpdateSavedRouteRequest req) {
        return savedRoutes.update(me, id, req);
    }

    @DeleteMapping("/api/v1/saved-routes/{id}")
    public CommonDtos.MessageResponse deleteRoute(@CurrentUserId UUID me, @PathVariable UUID id) {
        savedRoutes.delete(me, id);
        return new CommonDtos.MessageResponse("Saved route deleted");
    }
}
