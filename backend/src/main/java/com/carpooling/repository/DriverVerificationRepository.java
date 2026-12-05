package com.carpooling.repository;

import com.carpooling.entity.DriverVerification;
import com.carpooling.entity.VerificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DriverVerificationRepository extends JpaRepository<DriverVerification, UUID> {

    Optional<DriverVerification> findByUserId(UUID userId);

    List<DriverVerification> findByUserIdIn(Collection<UUID> userIds);

    /** PENDING also lists approved licences whose two-wheeler (bike) approval is waiting for review. */
    @Query("""
            select d from DriverVerification d
             where (:status is null or d.status = :status
                    or (:status = com.carpooling.entity.VerificationStatus.PENDING and d.bikeStatus = 'PENDING'))
             order by d.updatedAt asc
            """)
    Page<DriverVerification> adminList(@Param("status") VerificationStatus status, Pageable pageable);

    long countByStatus(VerificationStatus status);

    /** Pending licences plus approved ones waiting for bike approval (the admin's "needs attention" count). */
    @Query("select count(d) from DriverVerification d where d.status = com.carpooling.entity.VerificationStatus.PENDING or d.bikeStatus = 'PENDING'")
    long countNeedingReview();
}
