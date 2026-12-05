package com.carpooling.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Refer friends: both sides get extra free rides once the friend completes a first ride. */
public final class ReferralDtos {

    private ReferralDtos() {
    }

    public record ReferralFriend(CommonDtos.UserSummary friend, String status, int ridesEarned, Instant joinedAt) {
    }

    /** {@code canApplyCode}: the user may still enter a friend's code (not referred yet, no completed ride). */
    public record ReferralSummary(String code, int bonusRidesPerFriend, int invited, int rewarded, int bonusRidesEarned,
                                  CommonDtos.UserSummary referredBy, String referredByStatus, boolean canApplyCode,
                                  List<ReferralFriend> friends) {
    }

    public record ApplyCodeRequest(@NotBlank @Size(max = 16) String code) {
    }
}
