package com.carpooling.repository;

import com.carpooling.entity.Trip;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TripRepository extends JpaRepository<Trip, UUID> {

    /** Row lock for edits that read and then write seat counts. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Atomically takes seats. Returns 0 when there are not enough seats left (or the trip is no longer
     * bookable), so two accepts racing for the last seat can never both succeed.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE trips SET seats_available = seats_available - :seats, version = version + 1, updated_at = now()
             WHERE id = :tripId AND status = 'PUBLISHED' AND seats_available >= :seats
            """, nativeQuery = true)
    int reserveSeats(@Param("tripId") UUID tripId, @Param("seats") int seats);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE trips SET seats_available = LEAST(seats_total, seats_available + :seats), version = version + 1,
                   updated_at = now()
             WHERE id = :tripId
            """, nativeQuery = true)
    int releaseSeats(@Param("tripId") UUID tripId, @Param("seats") int seats);

    @Query("""
            select t from Trip t where t.driverId = :driverId and t.status in :statuses
            order by t.departureAt asc
            """)
    List<Trip> findByDriverAndStatuses(@Param("driverId") UUID driverId,
                                       @Param("statuses") Collection<Trip.Status> statuses);

    Page<Trip> findByDriverIdOrderByDepartureAtDesc(UUID driverId, Pageable pageable);

    /** Upcoming trips of a repeat-ride series. */
    List<Trip> findBySeriesIdAndStatusInAndDepartureAtAfterOrderByDepartureAtAsc(UUID seriesId,
            Collection<Trip.Status> statuses, Instant after);

    boolean existsByVehicleIdAndStatusIn(UUID vehicleId, Collection<Trip.Status> statuses);

    @Query("""
            select t from Trip t where t.status = 'PUBLISHED' and t.reminderSentAt is null
              and t.departureAt between :from and :to
            """)
    List<Trip> findNeedingReminder(@Param("from") Instant from, @Param("to") Instant to);

    /** Trips still published or in progress although they departed before {@code before}. */
    @Query("select t from Trip t where t.status in (com.carpooling.entity.Trip.Status.PUBLISHED, com.carpooling.entity.Trip.Status.IN_PROGRESS) and t.departureAt < :before")
    List<Trip> findStale(@Param("before") Instant before);

    @Query("select t from Trip t where (:status is null or t.status = :status) order by t.departureAt desc")
    Page<Trip> adminList(@Param("status") Trip.Status status, Pageable pageable);

    long countByStatus(Trip.Status status);

    long countByStatusAndDepartureAtAfter(Trip.Status status, Instant after);

    long countByDriverIdAndStatus(UUID driverId, Trip.Status status);
}
