package com.carpooling.repository;

import com.carpooling.entity.TripInvite;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TripInviteRepository extends JpaRepository<TripInvite, UUID> {

    List<TripInvite> findByRideRequestIdInOrderByCreatedAtDesc(Collection<UUID> requestIds);

    List<TripInvite> findByTripId(UUID tripId);

    List<TripInvite> findByRideRequestIdAndStatus(UUID requestId, TripInvite.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from TripInvite i where i.id = :id")
    Optional<TripInvite> findByIdForUpdate(@Param("id") UUID id);
}
