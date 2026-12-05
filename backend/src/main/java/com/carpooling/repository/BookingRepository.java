package com.carpooling.repository;

import com.carpooling.entity.Booking;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") UUID id);

    List<Booking> findByTripIdOrderByCreatedAtAsc(UUID tripId);

    List<Booking> findByTripIdAndStatusIn(UUID tripId, Collection<Booking.Status> statuses);

    Optional<Booking> findFirstByTripIdAndPassengerIdOrderByCreatedAtDesc(UUID tripId, UUID passengerId);

    boolean existsByTripIdAndStatusIn(UUID tripId, Collection<Booking.Status> statuses);

    List<Booking> findByPassengerIdAndTripIdInOrderByCreatedAtDesc(UUID passengerId, Collection<UUID> tripIds);

    @Query("""
            select b from Booking b, Trip t where t.id = b.tripId and b.passengerId = :passengerId
              and b.status in :statuses and t.departureAt >= :from and t.departureAt < :to
            order by t.departureAt asc
            """)
    List<Booking> findForPassenger(@Param("passengerId") UUID passengerId,
                                   @Param("statuses") Collection<Booking.Status> statuses,
                                   @Param("from") Instant from, @Param("to") Instant to);

    /** Pending requests whose trip has already departed (they can no longer be accepted). */
    @Query("""
            select b from Booking b, Trip t where t.id = b.tripId and b.status = 'PENDING' and t.departureAt < :now
            """)
    List<Booking> findExpiredPending(@Param("now") Instant now);

    @Query("""
            select b from Booking b where (:status is null or b.status = :status)
              and (:tripId is null or b.tripId = :tripId) order by b.createdAt desc
            """)
    Page<Booking> adminList(@Param("status") Booking.Status status, @Param("tripId") UUID tripId, Pageable pageable);

    long countByStatus(Booking.Status status);

    long countByPassengerIdAndStatus(UUID passengerId, Booking.Status status);
}
