package com.carpooling.repository;

import com.carpooling.entity.Report;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, UUID> {

    List<Report> findByReporterIdOrderByCreatedAtDesc(UUID reporterId);

    @Query("select r from Report r where (:status is null or r.status = :status) order by r.createdAt desc")
    Page<Report> adminList(@Param("status") Report.Status status, Pageable pageable);

    long countByStatus(Report.Status status);

    long countByReportedUserId(UUID reportedUserId);

    long countByReporterIdAndCreatedAtAfter(UUID reporterId, Instant after);
}
