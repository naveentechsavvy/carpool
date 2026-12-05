package com.carpooling.repository;

import com.carpooling.entity.SavedRoute;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SavedRouteRepository extends JpaRepository<SavedRoute, UUID> {

    List<SavedRoute> findByPassengerIdOrderByCreatedAtDesc(UUID passengerId);

    List<SavedRoute> findByPairId(UUID pairId);

    @Query("select count(r) from SavedRoute r where r.passengerId = :p and r.active = true")
    long countActive(@Param("p") UUID passengerId);
}
