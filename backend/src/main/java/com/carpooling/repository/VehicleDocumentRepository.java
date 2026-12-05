package com.carpooling.repository;

import com.carpooling.entity.VehicleDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VehicleDocumentRepository extends JpaRepository<VehicleDocument, UUID> {

    List<VehicleDocument> findByVehicleIdOrderByCreatedAtDesc(UUID vehicleId);

    Optional<VehicleDocument> findByIdAndVehicleId(UUID id, UUID vehicleId);

    boolean existsByVehicleIdAndDocumentType(UUID vehicleId, VehicleDocument.Type type);
}
