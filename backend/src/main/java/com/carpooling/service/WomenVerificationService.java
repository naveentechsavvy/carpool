package com.carpooling.service;

import com.carpooling.dto.UserDtos;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.entity.WomenVerification;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.StorageService;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.WomenVerificationRepository;
import com.carpooling.validation.FileValidator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Women-only section. A woman uploads a photo ID; an admin approves it. Only verified women can
 * see, offer or book women-only rides, so a self-declared profile gender is not enough on its own.
 */
@Service
public class WomenVerificationService {

    private final WomenVerificationRepository repo;
    private final UserProfileRepository profiles;
    private final StorageService storage;
    private final AuditService audit;

    public WomenVerificationService(WomenVerificationRepository repo, UserProfileRepository profiles,
                                    StorageService storage, AuditService audit) {
        this.repo = repo;
        this.profiles = profiles;
        this.storage = storage;
        this.audit = audit;
    }

    /** True only when an admin approved the user's ID and the profile gender is female. */
    @Transactional(readOnly = true)
    public boolean isVerifiedWoman(UUID userId) {
        if (userId == null || !repo.existsByUserIdAndStatus(userId, VerificationStatus.APPROVED)) {
            return false;
        }
        return profiles.findById(userId).map(UserProfile::getGender).orElse(null) == UserProfile.Gender.FEMALE;
    }

    @Transactional(readOnly = true)
    public UserDtos.WomenStatus status(UUID userId) {
        WomenVerification w = repo.findByUserId(userId).orElse(null);
        boolean fpo = profiles.findById(userId).map(UserProfile::isFemalePassengersOnly).orElse(false);
        boolean verified = isVerifiedWoman(userId);
        return new UserDtos.WomenStatus(w == null ? null : w.getStatus(), w == null ? null : w.getRejectionReason(),
                verified, verified && fpo);
    }

    @Transactional
    public UserDtos.WomenStatus submit(UUID userId, MultipartFile document) {
        UserProfile profile = profiles.findById(userId).orElseThrow(() -> ApiException.notFound("Profile"));
        if (profile.getGender() != UserProfile.Gender.FEMALE) {
            throw ApiException.badRequest("GENDER_REQUIRED",
                    "Set your gender to Female in Edit profile before applying for the women-only section");
        }
        WomenVerification w = repo.findByUserId(userId).orElse(null);
        if (w != null && w.getStatus() == VerificationStatus.APPROVED) {
            throw ApiException.conflict("ALREADY_VERIFIED", "You are already verified for the women-only section");
        }
        StorageService.StoredFile file = storage.store("women-verifications/" + userId, document, FileValidator.DOCUMENTS);
        String oldKey = null;
        if (w == null) {
            w = new WomenVerification(userId);
        } else {
            oldKey = w.getDocumentKey();
        }
        w.setDocumentKey(file.key());
        w.setDocumentType(file.contentType());
        w.setStatus(VerificationStatus.PENDING);
        w.setRejectionReason(null);
        w.setReviewedBy(null);
        w.setReviewedAt(null);
        w = repo.saveAndFlush(w);
        storage.deleteQuietly(oldKey);
        audit.record(userId, "WOMEN_VERIFICATION_SUBMITTED", "WOMEN_VERIFICATION", w.getId(), null);
        return status(userId);
    }

    @Transactional(readOnly = true)
    public StorageService.FileContent document(UUID userId) {
        WomenVerification w = repo.findByUserId(userId).orElseThrow(() -> ApiException.notFound("Women verification"));
        return storage.read(w.getDocumentKey());
    }

    /** "Accept only female passengers": every trip this driver offers becomes women-only. */
    @Transactional
    public UserDtos.WomenStatus setFemalePassengersOnly(UUID userId, boolean on) {
        if (on && !isVerifiedWoman(userId)) {
            throw ApiException.forbidden("Only verified women can accept female passengers only");
        }
        UserProfile profile = profiles.findById(userId).orElseThrow(() -> ApiException.notFound("Profile"));
        profile.setFemalePassengersOnly(on);
        return status(userId);
    }

    @Transactional(readOnly = true)
    public boolean femalePassengersOnly(UUID userId) {
        return isVerifiedWoman(userId)
                && profiles.findById(userId).map(UserProfile::isFemalePassengersOnly).orElse(false);
    }
}
