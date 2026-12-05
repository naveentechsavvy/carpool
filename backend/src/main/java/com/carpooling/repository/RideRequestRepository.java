package com.carpooling.repository;

import com.carpooling.entity.RideRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RideRequestRepository extends JpaRepository<RideRequest, UUID> {

    List<RideRequest> findTop50ByPassengerIdOrderByCreatedAtDesc(UUID passengerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RideRequest r where r.id = :id")
    Optional<RideRequest> findByIdForUpdate(@Param("id") UUID id);

    @Query("select count(r) from RideRequest r where r.passengerId = :p and r.status = com.carpooling.entity.RideRequest.Status.ACTIVE and r.latestDeparture > :now")
    long countOpen(@Param("p") UUID passengerId, @Param("now") Instant now);

    @Query("select count(r) from RideRequest r where r.status = com.carpooling.entity.RideRequest.Status.ACTIVE and r.latestDeparture > :now")
    long countAllOpen(@Param("now") Instant now);

}
