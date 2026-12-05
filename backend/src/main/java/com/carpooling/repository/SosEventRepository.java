package com.carpooling.repository;

import com.carpooling.entity.SosEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SosEventRepository extends JpaRepository<SosEvent, java.util.UUID> {

    @Query("select s from SosEvent s where (:status is null or s.status = :status) order by s.createdAt desc")
    Page<SosEvent> adminList(@Param("status") SosEvent.Status status, Pageable pageable);

    long countByStatus(SosEvent.Status status);
}
