package com.carpooling.service;

import com.carpooling.dto.VehicleDtos;
import com.carpooling.entity.Trip;
import com.carpooling.entity.Vehicle;
import com.carpooling.entity.VehicleDocument;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.StorageService;
import com.carpooling.mapper.VehicleMapper;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.VehicleDocumentRepository;
import com.carpooling.repository.VehicleRepository;
import com.carpooling.validation.FileValidator;
import com.carpooling.validation.PlateMatcher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
public class VehicleService {

    private static final List<Trip.Status> ACTIVE_TRIP = List.of(Trip.Status.DRAFT, Trip.Status.PUBLISHED, Trip.Status.IN_PROGRESS);

    private final VehicleRepository vehicles;
    private final VehicleDocumentRepository documents;
    private final TripRepository trips;
    private final StorageService storage;
    private final AuditService audit;

    public VehicleService(VehicleRepository vehicles, VehicleDocumentRepository documents, TripRepository trips,
                          StorageService storage, AuditService audit) {
        this.vehicles = vehicles;
        this.documents = documents;
        this.trips = trips;
        this.storage = storage;
        this.audit = audit;
    }

    @Transactional
    public VehicleDtos.VehicleResponse create(UUID ownerId, VehicleDtos.VehicleRequest req) {
        String reg = normalizeRegistration(req.registrationNumber());
        if (vehicles.existsByRegistrationNumber(reg)) {
            throw ApiException.conflict("REGISTRATION_TAKEN", "A vehicle with this registration number is already registered");
        }
        Vehicle v = new Vehicle(ownerId);
        apply(v, req, reg);
        v = vehicles.saveAndFlush(v);
        audit.record(ownerId, "VEHICLE_ADDED", "VEHICLE", v.getId(), reg);
        return VehicleMapper.toResponse(v, List.of());
    }

    @Transactional(readOnly = true)
    public List<VehicleDtos.VehicleResponse> list(UUID ownerId) {
        return vehicles.findByOwnerIdAndActiveTrueOrderByCreatedAtDesc(ownerId).stream()
                .map(v -> VehicleMapper.toResponse(v, documents.findByVehicleIdOrderByCreatedAtDesc(v.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public VehicleDtos.VehicleResponse get(UUID ownerId, UUID vehicleId) {
        Vehicle v = owned(ownerId, vehicleId);
        return VehicleMapper.toResponse(v, documents.findByVehicleIdOrderByCreatedAtDesc(v.getId()));
    }

    /** Changing identifying details (registration, make, model, type) sends the vehicle back for review. */
    @Transactional
    public VehicleDtos.VehicleResponse update(UUID ownerId, UUID vehicleId, VehicleDtos.VehicleRequest req) {
        Vehicle v = owned(ownerId, vehicleId);
        if (!v.isActive()) {
            throw ApiException.notFound("Vehicle");
        }
        String reg = normalizeRegistration(req.registrationNumber());
        if (!reg.equals(v.getRegistrationNumber()) && vehicles.existsByRegistrationNumber(reg)) {
            throw ApiException.conflict("REGISTRATION_TAKEN", "A vehicle with this registration number is already registered");
        }
        boolean registrationChanged = !reg.equals(v.getRegistrationNumber());
        boolean identityChanged = registrationChanged
                || !req.make().trim().equalsIgnoreCase(v.getMake())
                || !req.model().trim().equalsIgnoreCase(v.getModel())
                || req.vehicleType() != v.getVehicleType()
                || !Objects.equals(req.seatCapacity(), v.getSeatCapacity());
        apply(v, req, reg);
        if (identityChanged && v.getVerificationStatus() != VerificationStatus.PENDING) {
            v.setVerificationStatus(VerificationStatus.PENDING);
            v.setRejectionReason(null);
            v.setReviewedAt(null);
            v.setReviewedBy(null);
        }
        List<VehicleDocument> docs = documents.findByVehicleIdOrderByCreatedAtDesc(v.getId());
        if (registrationChanged) {
            // A photo's plate result was for the old number: compare what was read with the new number.
            for (VehicleDocument d : docs) {
                if (d.getDocumentType() == VehicleDocument.Type.PHOTO && d.getPlateRead() != null) {
                    d.setPlateCheck(d.getPlateRead(), PlateMatcher.matches(reg, d.getPlateRead())
                            ? VehicleDocument.PlateCheck.MATCHED : VehicleDocument.PlateCheck.MISMATCH);
                }
            }
        }
        return VehicleMapper.toResponse(v, docs);
    }

    /** Soft delete: the vehicle is kept for trip history but can no longer be used. */
    @Transactional
    public void remove(UUID ownerId, UUID vehicleId) {
        Vehicle v = owned(ownerId, vehicleId);
        if (trips.existsByVehicleIdAndStatusIn(vehicleId, ACTIVE_TRIP)) {
            throw ApiException.conflict("VEHICLE_IN_USE", "This vehicle is used by an upcoming trip");
        }
        v.setActive(false);
        audit.record(ownerId, "VEHICLE_REMOVED", "VEHICLE", vehicleId, null);
    }

    @Transactional
    public VehicleDtos.DocumentResponse uploadDocument(UUID ownerId, UUID vehicleId, VehicleDocument.Type type,
                                                       MultipartFile file) {
        return uploadDocument(ownerId, vehicleId, type, file, null);
    }

    /**
     * For a PHOTO, {@code plateRead} is the number plate text the app read from the photo (null if the
     * app could not check, e.g. in a browser). The server compares it with the registration number itself
     * and stores the result for the admin, who still checks the photo before approving.
     */
    @Transactional
    public VehicleDtos.DocumentResponse uploadDocument(UUID ownerId, UUID vehicleId, VehicleDocument.Type type,
                                                       MultipartFile file, String plateRead) {
        Vehicle v = owned(ownerId, vehicleId);
        if (!v.isActive()) {
            throw ApiException.notFound("Vehicle");
        }
        var allowed = type == VehicleDocument.Type.PHOTO ? FileValidator.IMAGES : FileValidator.DOCUMENTS;
        StorageService.StoredFile stored = storage.store("vehicle-documents/" + vehicleId, file, allowed);
        VehicleDocument doc = new VehicleDocument(vehicleId, type, stored.key(), stored.contentType(), stored.size());
        if (type == VehicleDocument.Type.PHOTO) {
            v.setPhotoDueAt(null); // the photo an approval was waiting for has arrived
            String read = PlateMatcher.compact(plateRead);
            if (read.isEmpty()) {
                doc.setPlateCheck(null, VehicleDocument.PlateCheck.NOT_CHECKED);
            } else {
                read = read.length() > 32 ? read.substring(0, 32) : read;
                doc.setPlateCheck(read, PlateMatcher.matches(v.getRegistrationNumber(), read)
                        ? VehicleDocument.PlateCheck.MATCHED : VehicleDocument.PlateCheck.MISMATCH);
            }
        }
        doc = documents.save(doc);
        if (v.getVerificationStatus() == VerificationStatus.REJECTED) {
            v.setVerificationStatus(VerificationStatus.PENDING);
            v.setRejectionReason(null);
        }
        documents.flush();
        return VehicleMapper.document(v, doc);
    }

    /** Owner or admin only. */
    @Transactional(readOnly = true)
    public StorageService.FileContent documentContent(UUID viewerId, boolean viewerIsAdmin, UUID vehicleId, UUID docId) {
        Vehicle v = vehicles.findById(vehicleId).orElseThrow(() -> ApiException.notFound("Vehicle"));
        if (!viewerIsAdmin && !v.getOwnerId().equals(viewerId)) {
            throw ApiException.notFound("Vehicle");
        }
        VehicleDocument d = documents.findByIdAndVehicleId(docId, vehicleId)
                .orElseThrow(() -> ApiException.notFound("Document"));
        return storage.read(d.getObjectKey());
    }

    Vehicle owned(UUID ownerId, UUID vehicleId) {
        return vehicles.findByIdAndOwnerId(vehicleId, ownerId).orElseThrow(() -> ApiException.notFound("Vehicle"));
    }

    static String normalizeRegistration(String raw) {
        return raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private static void apply(Vehicle v, VehicleDtos.VehicleRequest req, String reg) {
        v.setVehicleType(req.vehicleType());
        v.setMake(req.make().trim());
        v.setModel(req.model().trim());
        v.setColor(req.color().trim());
        v.setManufactureYear(req.manufactureYear());
        v.setRegistrationNumber(reg);
        v.setPowerType(req.powerType() == null ? Vehicle.PowerType.FUEL : req.powerType());
        // A bike or scooter always carries the rider plus exactly one passenger.
        v.setSeatCapacity(req.vehicleType() == Vehicle.Type.BIKE ? (short) 2 : req.seatCapacity());
    }
}
