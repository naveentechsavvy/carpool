package com.carpooling.repository;

import com.carpooling.entity.TripStop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface TripStopRepository extends JpaRepository<TripStop, UUID> {

    List<TripStop> findByTripIdOrderBySeqAsc(UUID tripId);

    List<TripStop> findByTripIdInOrderBySeqAsc(java.util.Collection<UUID> tripIds);

    @Modifying(flushAutomatically = true)
    @Query("delete from TripStop s where s.tripId = :tripId")
    void deleteByTripId(@Param("tripId") UUID tripId);
}
