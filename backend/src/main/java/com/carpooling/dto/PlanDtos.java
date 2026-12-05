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

/** Driver plans (free rides, subscription, commission), earnings and payouts. */
public final class PlanDtos {

    private PlanDtos() {
    }

    public enum Plan { MONTHLY, YEARLY }

    /** The numbers admins can change. */
    public record PlanSettings(@Min(0) @Max(1000) int freeRides,
                               @NotNull @DecimalMin("0") @DecimalMax("50") BigDecimal commissionPercent,
                               @NotNull @DecimalMin("1") @DecimalMax("100000") BigDecimal priceMonthly,
                               @NotNull @DecimalMin("1") @DecimalMax("1000000") BigDecimal priceYearly,
                               // Extra free rides each side gets per successful referral (null = keep as is).
                               @Min(0) @Max(100) Integer referralBonusRides,
                               // Bike riders (only bikes, no car): cheaper plan, and limits that keep bike
                               // pooling short and cost-sharing. Null = keep as is.
                               @DecimalMin("1") @DecimalMax("100000") BigDecimal bikePriceMonthly,
                               @DecimalMin("1") @DecimalMax("1000000") BigDecimal bikePriceYearly,
                               @Min(5) @Max(500) Integer bikeMaxKm,
                               @DecimalMin("1") @DecimalMax("50") BigDecimal bikeMaxPricePerKm) {
        public PlanSettings(int freeRides, BigDecimal commissionPercent, BigDecimal priceMonthly, BigDecimal priceYearly,
                            Integer referralBonusRides) {
            this(freeRides, commissionPercent, priceMonthly, priceYearly, referralBonusRides, null, null, null, null);
        }
    }

    /**
     * Everything the driver's "Earnings & plan" page shows. {@code commissionPercentNow} is what the next
     * paid booking would cost them (0 while on free rides or subscribed).
     */
    public record DriverPlanResponse(int freeRides, int bonusRides, long completedRides, long freeRidesLeft, boolean subscribed,
                                     Instant subscriptionEndsAt, BigDecimal commissionPercentNow,
                                     BigDecimal commissionPercent, BigDecimal priceMonthly, BigDecimal priceYearly,
                                     boolean paymentsEnabled, BigDecimal pendingAmount, BigDecimal paidOutAmount,
                                     BigDecimal totalEarned, String payoutUpiId, String payoutAccountName,
                                     boolean bikeRider) {
    }

    public record SubscribeRequest(@NotNull Plan plan) {
    }

    public record EarningResponse(UUID id, UUID tripId, String route, Instant departureAt, BigDecimal gross,
                                  BigDecimal commissionPercent, BigDecimal commission, BigDecimal net, String reason,
                                  String status, Instant createdAt) {
    }

    public record PayoutDetailsRequest(
            @NotBlank @Size(max = 100) @Pattern(regexp = "^[A-Za-z0-9._-]{2,256}@[A-Za-z]{2,64}$",
                    message = "Enter a valid UPI ID, e.g. name@okaxis") String upiId,
            @NotBlank @Size(min = 2, max = 100) String accountName) {
    }

    // ---- admin

    public record SubscriptionRow(UUID id, CommonDtos.UserSummary driver, String phone, String plan, BigDecimal amount,
                                  String status, Instant startsAt, Instant endsAt, String note, Instant createdAt) {
    }

    public record GiftRequest(@Min(1) @Max(366) int days, @Size(max = 300) String note) {
    }

    public record PayoutDueRow(CommonDtos.UserSummary driver, String phone, String upiId, String accountName,
                               BigDecimal amount, int bookings, Instant oldest) {
    }

    public record PayoutRequest(@NotNull UUID driverId, @NotBlank @Size(max = 100) String reference,
                                @Size(max = 300) String note) {
    }

    public record PayoutRow(UUID id, CommonDtos.UserSummary driver, BigDecimal amount, String upiId, String reference,
                            String note, Instant paidAt) {
    }

    public record PlanOverview(PlanSettings settings, long activeSubscriptions, BigDecimal subscriptionRevenue,
                               BigDecimal payoutsDue, BigDecimal commissionEarned, List<PayoutDueRow> due) {
    }
}
