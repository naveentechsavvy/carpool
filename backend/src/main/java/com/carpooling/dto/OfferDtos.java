package com.carpooling.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Offers: promo codes passengers apply to a booking before paying. The platform covers the discount. */
public final class OfferDtos {

    private OfferDtos() {
    }

    public enum DiscountType { PERCENT, FLAT }

    public enum VehicleKind { ANY, CAR, BIKE }

    /**
     * An offer as the app shows it. {@code usesLeftForMe}: how many more times this user may use it.
     * {@code available}: the user can use it now; otherwise {@code unavailableReason} says why.
     */
    public record OfferResponse(UUID id, String code, String title, String description, DiscountType discountType,
                                BigDecimal discountValue, BigDecimal maxDiscount, BigDecimal minFare,
                                boolean firstRideOnly, VehicleKind vehicleKind, Instant endsAt, int usesLeftForMe,
                                boolean available, String unavailableReason) {
    }

    public record OffersResponse(List<OfferResponse> offers, BigDecimal totalSaved, int offersUsed) {
    }

    public record CodeRequest(@NotBlank @Size(max = 20) String code) {
    }

    /** The offer applied to a booking: the fare, what it takes off, and what is left to pay. */
    public record AppliedOfferResponse(String code, String title, BigDecimal fare, BigDecimal discount,
                                       BigDecimal payable) {
    }

    // ---------------------------------------------------------------- admin

    public record PromoRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9]{3,20}$", message = "3 to 20 letters or digits") String code,
            @NotBlank @Size(max = 80) String title,
            @Size(max = 300) String description,
            @NotNull DiscountType discountType,
            @NotNull @DecimalMin("0.01") @DecimalMax("100000") BigDecimal discountValue,
            @DecimalMin("0.01") BigDecimal maxDiscount,
            @DecimalMin("0") BigDecimal minFare,
            Boolean firstRideOnly,
            VehicleKind vehicleKind,
            Boolean showInApp,
            Instant startsAt,
            Instant endsAt,
            @Min(1) Integer maxUses,
            @Min(1) @Max(100) Integer perUserLimit,
            Boolean active) {

        /** Missing flags: not first-ride-only, listed in the app, active. */
        public boolean firstRideOnlyOrDefault() { return Boolean.TRUE.equals(firstRideOnly); }
        public boolean showInAppOrDefault() { return !Boolean.FALSE.equals(showInApp); }
        public boolean activeOrDefault() { return !Boolean.FALSE.equals(active); }
    }

    public record PromoRow(UUID id, String code, String title, String description, DiscountType discountType,
                           BigDecimal discountValue, BigDecimal maxDiscount, BigDecimal minFare, boolean firstRideOnly,
                           VehicleKind vehicleKind, boolean showInApp, Instant startsAt, Instant endsAt,
                           Integer maxUses, int perUserLimit, boolean active, int used, BigDecimal totalDiscount,
                           Instant createdAt) {
    }

    public record ActiveRequest(@NotNull Boolean active) {
    }
}
