package com.carpooling.repository;

import com.carpooling.entity.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByProviderOrderId(String providerOrderId);

    Optional<Payment> findByProviderPaymentId(String providerPaymentId);

    Optional<Payment> findFirstByBookingIdAndStatusIn(UUID bookingId, Collection<Payment.Status> statuses);

    List<Payment> findByBookingIdOrderByCreatedAtDesc(UUID bookingId);

    List<Payment> findByBookingIdInOrderByCreatedAtDesc(Collection<UUID> bookingIds);

    Page<Payment> findByPayerIdOrderByCreatedAtDesc(UUID payerId, Pageable pageable);

    @Query("select p from Payment p where (:status is null or p.status = :status) order by p.createdAt desc")
    Page<Payment> adminList(@Param("status") Payment.Status status, Pageable pageable);

    @Query("select coalesce(sum(p.amount), 0) from Payment p where p.status = 'PAID'")
    BigDecimal totalPaid();
}
