package com.carpooling.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

public final class CommonDtos {

    private CommonDtos() {
    }

    public record PageResponse<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
        public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
            return new PageResponse<>(page.getContent().stream().map(mapper).toList(), page.getNumber(),
                    page.getSize(), page.getTotalElements(), page.getTotalPages());
        }

        public static <T> PageResponse<T> of(List<T> items, int page, int size, long total) {
            int pages = size == 0 ? 0 : (int) Math.ceil((double) total / size);
            return new PageResponse<>(items, page, size, total, pages);
        }
    }

    /** A named point on the map. */
    public record Location(
            @NotBlank @Size(max = 300) String address,
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double lat,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double lng) {
    }

    /** Public, non-sensitive view of a user shown on trips, bookings and chats. */
    public record UserSummary(UUID id, String fullName, String photoUrl, BigDecimal ratingAvg, int ratingCount,
                              boolean verifiedDriver) {
    }

    public record MessageResponse(String message) {
    }
}
