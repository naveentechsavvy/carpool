package com.carpooling.mapper;

import com.carpooling.dto.CommonDtos.UserSummary;
import com.carpooling.dto.UserDtos;
import com.carpooling.entity.DriverVerification;
import com.carpooling.entity.EmergencyContact;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.repository.DriverVerificationRepository;
import com.carpooling.repository.UserProfileRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class UserMapper {

    private final UserProfileRepository profiles;
    private final DriverVerificationRepository verifications;

    public UserMapper(UserProfileRepository profiles, DriverVerificationRepository verifications) {
        this.profiles = profiles;
        this.verifications = verifications;
    }

    /**
     * The photo's address. {@code ?v=} changes whenever a new photo is uploaded, so apps and browsers
     * that cached the old picture fetch the new one straight away.
     */
    public static String photoUrl(UUID userId, String photoKey) {
        return photoKey == null ? null
                : "/api/v1/users/" + userId + "/photo?v=" + Integer.toHexString(photoKey.hashCode());
    }

    public UserSummary summary(UUID userId) {
        return summaries(java.util.List.of(userId)).get(userId);
    }

    /** Loads profiles and licence verifications for many users in two queries. */
    public Map<UUID, UserSummary> summaries(Collection<UUID> userIds) {
        var ids = new HashSet<>(userIds);
        ids.remove(null);
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UserProfile> byId = profiles.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        LocalDate today = LocalDate.now();
        Map<UUID, Boolean> verified = verifications.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(DriverVerification::getUserId, v -> v.isApprovedAndValid(today)));
        Map<UUID, UserSummary> result = new HashMap<>();
        for (UUID id : ids) {
            UserProfile p = byId.get(id);
            result.put(id, p == null
                    ? new UserSummary(id, "Unknown user", null, BigDecimal.ZERO, 0, false)
                    : new UserSummary(id, p.getFullName(), photoUrl(id, p.getPhotoKey()), p.getRatingAvg(),
                    p.getRatingCount(), verified.getOrDefault(id, false)));
        }
        return result;
    }

    public static UserDtos.MeResponse me(User user, UserProfile profile, UserDtos.DriverStatus driver,
                                         UserDtos.WomenStatus women, String currentTermsVersion) {
        return new UserDtos.MeResponse(user.getId(), user.getPhone(), user.getEmail(), user.getRole().name(),
                user.getStatus().name(), profile.getFullName(), photoUrl(user.getId(), profile.getPhotoKey()),
                profile.getGender() == null ? null : profile.getGender().name(), profile.getDateOfBirth(),
                profile.getBio(), profile.getRatingAvg(), profile.getRatingCount(), user.getCreatedAt(), driver, women,
                user.isEmailVerified(), currentTermsVersion.equals(user.getTermsVersion()));
    }

    public static UserDtos.EmergencyContactResponse contact(EmergencyContact c) {
        return new UserDtos.EmergencyContactResponse(c.getId(), c.getName(), c.getPhone(), c.getRelationship());
    }
}
