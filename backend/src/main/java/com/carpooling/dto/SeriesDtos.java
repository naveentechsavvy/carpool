package com.carpooling.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Repeat rides and saved routes. Weekdays are ISO numbers: 1 = Monday ... 7 = Sunday. */
public final class SeriesDtos {

    private SeriesDtos() {
    }

    /** {@code trip.departureAt} gives the first day and the time of day; the ride repeats for {@code weeks}. */
    public record CreateSeriesRequest(
            @NotNull @Valid TripDtos.CreateTripRequest trip,
            @NotEmpty @Size(max = 7) List<@Min(1) @Max(7) Integer> days,
            @Min(1) @Max(8) int weeks,
            @Size(max = 40) String timezone) {
    }

    public record SeriesResponse(UUID id, CommonDtos.Location origin, CommonDtos.Location destination,
                                 List<Integer> days, String departureTime, LocalDate startDate, LocalDate endDate,
                                 boolean active, int seats, BigDecimal pricePerSeat, int upcomingTrips,
                                 int createdNow) {
    }

    public record CreateSavedRouteRequest(
            @NotNull @Valid CommonDtos.Location origin,
            @NotNull @Valid CommonDtos.Location destination,
            @NotEmpty @Size(max = 7) List<@Min(1) @Max(7) Integer> days,
            /** "HH:mm", local time. */
            @NotNull String leaveFrom,
            @NotNull String leaveUntil,
            @Min(1) @Max(6) int seats,
            Boolean womenOnly,
            Boolean autoRequest,
            @Size(max = 40) String timezone,
            /** Optional "I also travel back": the reverse route on the same days, in this time window. */
            @Valid ReturnTrip returnTrip,
            /** ANY (default), CAR or BIKE. */
            @jakarta.validation.constraints.Pattern(regexp = "ANY|CAR|BIKE") String vehiclePref) {
    }

    public record ReturnTrip(@NotNull String leaveFrom, @NotNull String leaveUntil) {
    }

    public record UpdateSavedRouteRequest(Boolean active, Boolean autoRequest) {
    }

    public record SavedRouteResponse(UUID id, CommonDtos.Location origin, CommonDtos.Location destination,
                                     List<Integer> days, String leaveFrom, String leaveUntil, int seats,
                                     boolean womenOnly, boolean autoRequest, boolean active,
                                     int requestsSent, int matchesFoundNow, UUID pairId, String vehiclePref) {
    }
}
