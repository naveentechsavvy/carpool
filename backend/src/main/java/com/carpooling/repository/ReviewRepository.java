package com.carpooling.repository;

import com.carpooling.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReviewRepository extends JpaRepository<Review, UUID> {

    Page<Review> findByRevieweeIdOrderByCreatedAtDesc(UUID revieweeId, Pageable pageable);

    boolean existsByBookingIdAndReviewerId(UUID bookingId, UUID reviewerId);

    List<Review> findByBookingId(UUID bookingId);
}
