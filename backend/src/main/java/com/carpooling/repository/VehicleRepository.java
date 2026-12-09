package com.carpooling.repository;

import com.carpooling.entity.Vehicle;
import com.carpooling.entity.VerificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findByOwnerIdAndActiveTrueOrderByCreatedAtDesc(UUID ownerId);

    List<Vehicle> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    Optional<Vehicle> findByIdAndOwnerId(UUID id, UUID ownerId);

    boolean existsByRegistrationNumber(String registrationNumber);

    boolean existsByOwnerIdAndActiveTrueAndVerificationStatus(UUID ownerId, VerificationStatus status);

    @Query("select v from Vehicle v where (:status is null or v.verificationStatus = :status) order by v.updatedAt asc")
    Page<Vehicle> adminList(@Param("status") VerificationStatus status, Pageable pageable);

    long countByVerificationStatus(VerificationStatus status);

    /** Approved without a photo, and the photo deadline has passed. */
    List<Vehicle> findByVerificationStatusAndPhotoDueAtBefore(VerificationStatus status, java.time.Instant now);
}
