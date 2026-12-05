package com.carpooling.repository;

import com.carpooling.entity.EmergencyContact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmergencyContactRepository extends JpaRepository<EmergencyContact, UUID> {

    @Query("select c from EmergencyContact c where c.userId = :userId order by c.name asc")
    List<EmergencyContact> findForUser(@Param("userId") UUID userId);

    Optional<EmergencyContact> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);

    boolean existsByUserIdAndPhone(UUID userId, String phone);
}
