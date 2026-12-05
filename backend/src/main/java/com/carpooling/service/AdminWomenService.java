package com.carpooling.service;

import com.carpooling.dto.AdminDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.entity.WomenVerification;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.StorageService;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.repository.WomenVerificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Admin review queue for the women-only section. */
@Service
public class AdminWomenService {

    private final WomenVerificationRepository repo;
    private final UserProfileRepository profiles;
    private final UserRepository users;
    private final UserMapper userMapper;
    private final StorageService storage;
    private final AuditService audit;
    private final NotificationService notifications;

    public AdminWomenService(WomenVerificationRepository repo, UserProfileRepository profiles, UserRepository users,
                             UserMapper userMapper, StorageService storage, AuditService audit,
                             NotificationService notifications) {
        this.repo = repo;
        this.profiles = profiles;
        this.users = users;
        this.userMapper = userMapper;
        this.storage = storage;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<AdminDtos.AdminWomenVerificationResponse> list(VerificationStatus status, int page,
                                                                                   int size) {
        Page<WomenVerification> result = repo.adminList(status, PageRequest.of(page, size));
        List<UUID> ids = result.getContent().stream().map(WomenVerification::getUserId).toList();
        Map<UUID, CommonDtos.UserSummary> s = userMapper.summaries(ids);
        Map<UUID, String> phones = users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getPhone));
        Map<UUID, UserProfile> p = profiles.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        return CommonDtos.PageResponse.of(result, w -> {
            UserProfile prof = p.get(w.getUserId());
            String gender = prof == null || prof.getGender() == null ? null : prof.getGender().name();
            return new AdminDtos.AdminWomenVerificationResponse(w.getId(), s.get(w.getUserId()),
                    phones.get(w.getUserId()), gender, w.getStatus().name(), w.getRejectionReason(), w.getUpdatedAt(),
                    w.getReviewedAt(), "/api/v1/admin/women-verifications/" + w.getId() + "/document");
        });
    }

    @Transactional(readOnly = true)
    public StorageService.FileContent document(UUID id) {
        return storage.read(get(id).getDocumentKey());
    }

    @Transactional
    public void review(UUID adminId, UUID id, boolean approve, String reason) {
        WomenVerification w = get(id);
        UserProfile profile = profiles.findById(w.getUserId()).orElseThrow(() -> ApiException.notFound("Profile"));
        w.setStatus(approve ? VerificationStatus.APPROVED : VerificationStatus.REJECTED);
        w.setRejectionReason(approve ? null : reason);
        w.setReviewedBy(adminId);
        w.setReviewedAt(Instant.now());
        if (approve) {
            // The admin has checked the ID, so the profile gender is set to match.
            profile.setGender(UserProfile.Gender.FEMALE);
        } else {
            profile.setFemalePassengersOnly(false);
        }
        audit.record(adminId, approve ? "WOMEN_VERIFICATION_APPROVED" : "WOMEN_VERIFICATION_REJECTED",
                "WOMEN_VERIFICATION", id, reason);
        notifications.notify(w.getUserId(), NotificationService.VERIFICATION_UPDATE,
                approve ? "Women-only section unlocked" : "Women-only verification not approved",
                approve ? "You're verified. You can now find, offer and book women-only rides."
                        : "Your women-only verification was not approved: " + reason,
                Map.of("kind", "WOMEN"));
    }

    private WomenVerification get(UUID id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("Women verification"));
    }
}
