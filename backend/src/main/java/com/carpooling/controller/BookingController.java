package com.carpooling.controller;

import com.carpooling.dto.BookingDtos;
import com.carpooling.dto.PaymentDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.dto.UserDtos;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.BookingService;
import com.carpooling.service.PaymentService;
import com.carpooling.service.ReviewService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Bookings")
public class BookingController {

    private final BookingService bookings;
    private final ReviewService reviews;
    private final PaymentService payments;

    public BookingController(BookingService bookings, ReviewService reviews, PaymentService payments) {
        this.bookings = bookings;
        this.reviews = reviews;
        this.payments = payments;
    }

    @PostMapping("/api/v1/trips/{tripId}/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingDtos.BookingResponse request(@CurrentUserId UUID me, @PathVariable UUID tripId,
                                               @Valid @RequestBody BookingDtos.BookingRequest req) {
        return bookings.request(me, tripId, req);
    }

    @GetMapping("/api/v1/bookings/mine")
    public List<BookingDtos.MyBookingResponse> mine(@CurrentUserId UUID me,
                                                    @RequestParam(defaultValue = "upcoming") String scope) {
        return bookings.mine(me, scope);
    }

    @GetMapping("/api/v1/bookings/{bookingId}")
    public BookingDtos.MyBookingResponse get(@CurrentUserId UUID me, @PathVariable UUID bookingId) {
        return bookings.get(me, bookingId);
    }

    @PostMapping("/api/v1/bookings/{bookingId}/plate-check")
    @io.swagger.v3.oas.annotations.Operation(summary = "Bike rides: the passenger confirms the number plate matches")
    public BookingDtos.MyBookingResponse plateCheck(@CurrentUserId UUID me, @PathVariable UUID bookingId) {
        return bookings.confirmPlate(me, bookingId);
    }

    @PostMapping("/api/v1/bookings/{bookingId}/accept")
    public BookingDtos.BookingResponse accept(@CurrentUserId UUID me, @PathVariable UUID bookingId) {
        return bookings.accept(me, bookingId);
    }

    @PostMapping("/api/v1/bookings/{bookingId}/reject")
    public BookingDtos.BookingResponse reject(@CurrentUserId UUID me, @PathVariable UUID bookingId,
                                              @Valid @RequestBody(required = false) TripDtos.ReasonRequest req) {
        return bookings.reject(me, bookingId, req == null ? null : req.reason());
    }

    @PostMapping("/api/v1/bookings/{bookingId}/cancel")
    public BookingDtos.CancelResult cancel(@CurrentUserId UUID me, @PathVariable UUID bookingId,
                                           @Valid @RequestBody(required = false) TripDtos.ReasonRequest req) {
        return bookings.cancel(me, bookingId, req == null ? null : req.reason());
    }

    @PostMapping("/api/v1/bookings/{bookingId}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDtos.ReviewResponse review(@CurrentUserId UUID me, @PathVariable UUID bookingId,
                                          @Valid @RequestBody BookingDtos.ReviewRequest req) {
        return reviews.create(me, bookingId, req);
    }

    @PostMapping("/api/v1/bookings/{bookingId}/payments/order")
    public PaymentDtos.CheckoutOrderResponse paymentOrder(@CurrentUserId UUID me, @PathVariable UUID bookingId) {
        return payments.createOrder(me, bookingId);
    }
}
