package com.carpooling.service;

import com.carpooling.dto.VehicleDtos;
import com.carpooling.entity.DriverVerification;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.StorageService;
import com.carpooling.mapper.VehicleMapper;
import com.carpooling.repository.DriverVerificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** "Register as a driver": the user submits a driving licence; an admin approves or rejects it. */
@Service
public class DriverService {

    private static final Pattern LICENCE = Pattern.compile("^[A-Z0-9 -]{5,20}$");

    private final DriverVerificationRepository repo;
    private final StorageService storage;
    private final AuditService audit;

    public DriverService(DriverVerificationRepository repo, StorageService storage, AuditService audit) {
        this.repo = repo;
        this.storage = storage;
        this.audit = audit;
    }

    @Transactional
    public VehicleDtos.DriverVerificationResponse submit(UUID userId, String licenceNumber, LocalDate licenceExpiry,
                                                         MultipartFile document) {
        return submit(userId, licenceNumber, licenceExpiry, document, "CAR");
    }

    /** {@code covers}: CAR, BIKE or BOTH (what the licence allows; the admin checks it against the photo). */
    @Transactional
    public VehicleDtos.DriverVerificationResponse submit(UUID userId, String licenceNumber, LocalDate licenceExpiry,
                                                         MultipartFile document, String covers) {
        String c = covers == null ? "CAR" : covers.trim().toUpperCase(Locale.ROOT);
        if (!c.equals("CAR") && !c.equals("BIKE") && !c.equals("BOTH")) {
            throw ApiException.badRequest("INVALID_LICENCE_CLASS", "Choose what your licence covers: car, bike or both");
        }
        String number = licenceNumber == null ? "" : licenceNumber.trim().toUpperCase(Locale.ROOT);
        if (!LICENCE.matcher(number).matches()) {
            throw ApiException.badRequest("INVALID_LICENCE", "Enter a valid driving licence number");
        }
        if (licenceExpiry == null || !licenceExpiry.isAfter(LocalDate.now())) {
            throw ApiException.badRequest("LICENCE_EXPIRED", "The driving licence must not be expired");
        }
        DriverVerification dv = repo.findByUserId(userId).orElse(null);
        if (dv != null && dv.isApprovedAndValid(LocalDate.now())) {
            throw ApiException.conflict("ALREADY_VERIFIED", "Your driving licence is already verified");
        }
        StorageService.StoredFile file = storage.store("driver-licences/" + userId, document,
                com.carpooling.validation.FileValidator.DOCUMENTS);
        String oldKey = null;
        if (dv == null) {
            dv = new DriverVerification(userId);
        } else {
            oldKey = dv.getDocumentKey();
        }
        dv.setLicenceNumber(number);
        dv.setLicenceExpiry(licenceExpiry);
        dv.setDocumentKey(file.key());
        dv.setDocumentType(file.contentType());
        dv.setStatus(VerificationStatus.PENDING);
        dv.setRejectionReason(null);
        dv.setCoversCar(!c.equals("BIKE"));
        dv.setBikeStatus(c.equals("CAR") ? "NONE" : "PENDING");
        dv.setBikeRejectionReason(null);
        dv.setReviewedBy(null);
        dv.setReviewedAt(null);
        dv = repo.saveAndFlush(dv);
        storage.deleteQuietly(oldKey);
        audit.record(userId, "DRIVER_LICENCE_SUBMITTED", "DRIVER_VERIFICATION", dv.getId(), null);
        return VehicleMapper.verification(dv);
    }

    /**
     * "My licence also covers bikes": asks the team to approve two-wheelers on an already-submitted licence.
     * A car approval stays in place meanwhile.
     */
    @Transactional
    public VehicleDtos.DriverVerificationResponse requestBike(UUID userId) {
        DriverVerification dv = repo.findByUserId(userId)
                .orElseThrow(() -> ApiException.badRequest("NO_LICENCE", "Upload your driving licence first"));
        if ("APPROVED".equals(dv.getBikeStatus())) {
            throw ApiException.conflict("ALREADY_VERIFIED", "Bikes are already approved on your licence");
        }
        dv.setBikeStatus("PENDING");
        dv.setBikeRejectionReason(null);
        audit.record(userId, "BIKE_LICENCE_REQUESTED", "DRIVER_VERIFICATION", dv.getId(), null);
        return VehicleMapper.verification(dv);
    }

    @Transactional(readOnly = true)
    public VehicleDtos.DriverVerificationResponse get(UUID userId) {
        return VehicleMapper.verification(repo.findByUserId(userId)
                .orElseThrow(() -> ApiException.notFound("Driver verification")));
    }

    @Transactional(readOnly = true)
    public StorageService.FileContent document(UUID userId) {
        DriverVerification dv = repo.findByUserId(userId).orElseThrow(() -> ApiException.notFound("Driver verification"));
        return storage.read(dv.getDocumentKey());
    }
}
