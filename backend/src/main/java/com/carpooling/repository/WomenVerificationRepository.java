package com.carpooling.repository;

import com.carpooling.entity.VerificationStatus;
import com.carpooling.entity.WomenVerification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WomenVerificationRepository extends JpaRepository<WomenVerification, UUID> {

    Optional<WomenVerification> findByUserId(UUID userId);

    boolean existsByUserIdAndStatus(UUID userId, VerificationStatus status);

    @Query("select w from WomenVerification w where (:status is null or w.status = :status) order by w.updatedAt asc")
    Page<WomenVerification> adminList(@Param("status") VerificationStatus status, Pageable pageable);

    long countByStatus(VerificationStatus status);
}
