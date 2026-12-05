package com.carpooling.service;

import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.UserDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Review;
import com.carpooling.entity.Trip;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.ReviewRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserProfileRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** After a completed trip the passenger rates the driver and the driver rates the passenger, once each. */
@Service
public class ReviewService {

    private final ReviewRepository reviews;
    private final BookingRepository bookings;
    private final TripRepository trips;
    private final UserProfileRepository profiles;
    private final UserMapper users;

    public ReviewService(ReviewRepository reviews, BookingRepository bookings, TripRepository trips,
                         UserProfileRepository profiles, UserMapper users) {
        this.reviews = reviews;
        this.bookings = bookings;
        this.trips = trips;
        this.profiles = profiles;
        this.users = users;
    }

    @Transactional
    public UserDtos.ReviewResponse create(UUID reviewerId, UUID bookingId, BookingDtos.ReviewRequest req) {
        Booking b = bookings.findById(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        Trip trip = trips.findById(b.getTripId()).orElseThrow(() -> ApiException.notFound("Trip"));
        UUID reviewee;
        if (b.getPassengerId().equals(reviewerId)) {
            reviewee = trip.getDriverId();
        } else if (trip.getDriverId().equals(reviewerId)) {
            reviewee = b.getPassengerId();
        } else {
            throw ApiException.notFound("Booking");
        }
        if (b.getStatus() != Booking.Status.COMPLETED) {
            throw ApiException.conflict("TRIP_NOT_COMPLETED", "You can leave a review after the trip is completed");
        }
        if (reviews.existsByBookingIdAndReviewerId(bookingId, reviewerId)) {
            throw ApiException.conflict("ALREADY_REVIEWED", "You have already reviewed this trip");
        }
        Review r;
        try {
            r = reviews.saveAndFlush(new Review(bookingId, trip.getId(), reviewerId, reviewee, req.rating(),
                    AuthService.blankToNull(req.comment())));
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("ALREADY_REVIEWED", "You have already reviewed this trip");
        }
        profiles.addRating(reviewee, req.rating());
        return new UserDtos.ReviewResponse(r.getId(), r.getTripId(), users.summary(reviewerId), r.getRating(),
                r.getComment(), r.getCreatedAt());
    }
}
