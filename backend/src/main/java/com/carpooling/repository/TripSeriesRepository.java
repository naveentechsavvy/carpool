package com.carpooling.repository;

import com.carpooling.entity.TripSeries;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface TripSeriesRepository extends JpaRepository<TripSeries, UUID> {

    List<TripSeries> findByDriverIdOrderByCreatedAtDesc(UUID driverId);

    /** Active series that still have days to create within the coming week. */
    @Query("select s from TripSeries s where s.active = true and s.endDate >= :today "
            + "and (s.generatedUntil is null or s.generatedUntil < :horizon)")
    List<TripSeries> needingGeneration(@Param("today") LocalDate today, @Param("horizon") LocalDate horizon);

    @Query("select s from TripSeries s where s.active = true and s.endDate < :today")
    List<TripSeries> finished(@Param("today") LocalDate today);
}
