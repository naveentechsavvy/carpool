package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Trip;
import com.carpooling.mapper.TripMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Background jobs: departure reminders and expiring requests the driver never answered. */
@Component
public class TripScheduler {

    private static final Logger log = LoggerFactory.getLogger(TripScheduler.class);

    private final TripRepository trips;
    private final BookingRepository bookings;
    private final NotificationService notifications;
    private final AppProperties props;
    private final org.springframework.context.ApplicationEventPublisher events;

    public TripScheduler(TripRepository trips, BookingRepository bookings, NotificationService notifications,
                         AppProperties props, org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.trips = trips;
        this.bookings = bookings;
        this.notifications = notifications;
        this.props = props;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    @Transactional
    public void sendReminders() {
        Instant now = Instant.now();
        List<Trip> due = trips.findNeedingReminder(now, now.plus(Duration.ofMinutes(props.trips().reminderMinutesBefore())));
        for (Trip t : due) {
            long minutes = Math.max(1, Duration.between(now, t.getDepartureAt()).toMinutes());
            Map<String, String> data = Map.of("tripId", t.getId().toString());
            notifications.notify(t.getDriverId(), NotificationService.TRIP_REMINDER, "Trip starts soon",
                    TripMapper.title(t) + " departs in about " + minutes + " minutes.", data);
            for (Booking b : bookings.findByTripIdAndStatusIn(t.getId(), List.of(Booking.Status.ACCEPTED))) {
                notifications.notify(b.getPassengerId(), NotificationService.TRIP_REMINDER, "Your ride is coming up",
                        TripMapper.title(t) + " departs in about " + minutes + " minutes. Be at " + b.getPickupAddress() + ".",
                        data);
            }
            t.setReminderSentAt(now);
        }
        if (!due.isEmpty()) {
            log.info("Sent departure reminders for {} trip(s)", due.size());
        }
    }

    /**
     * Closes trips the driver never started or never completed, some hours after departure, so they
     * don't stay "upcoming" forever:
     * <ul>
     *   <li>with confirmed passengers: marked completed (the driver most likely forgot to tap), so both
     *       can rate; passengers are told they can report it if the ride did not happen;</li>
     *   <li>without confirmed passengers: marked expired (cancelled), open requests are closed.</li>
     * </ul>
     */
    @Scheduled(fixedDelay = 600_000, initialDelay = 90_000)
    @Transactional
    public void closeStaleTrips() {
        closeStaleTrips(Instant.now());
    }

    @Transactional
    public int closeStaleTrips(Instant now) {
        Instant before = now.minus(Duration.ofHours(props.trips().autoCloseHoursAfter()));
        List<Trip> stale = trips.findStale(before);
        for (Trip t : stale) {
            Map<String, String> data = Map.of("tripId", t.getId().toString());
            List<Booking> active = bookings.findByTripIdAndStatusIn(t.getId(),
                    List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED));
            boolean hadPassengers = active.stream().anyMatch(b -> b.getStatus() == Booking.Status.ACCEPTED);
            for (Booking b : active) {
                if (b.getStatus() == Booking.Status.ACCEPTED) {
                    b.setStatus(Booking.Status.COMPLETED);
                    b.setCompletedAt(now);
                    notifications.notify(b.getPassengerId(), NotificationService.TRIP_COMPLETED, "Trip marked as completed",
                            TripMapper.title(t) + " was marked completed automatically. Please rate your driver, "
                                    + "or report a problem if the ride did not happen.",
                            Map.of("tripId", t.getId().toString(), "bookingId", b.getId().toString()));
                } else {
                    b.setStatus(Booking.Status.CANCELLED);
                    b.setCancellationReason("The trip's departure time has passed");
                    b.setCancelledAt(now);
                }
            }
            if (hadPassengers) {
                t.setStatus(Trip.Status.COMPLETED);
                events.publishEvent(new DriverPlanService.TripCompletedEvent(t.getId()));
                notifications.notify(t.getDriverId(), NotificationService.TRIP_COMPLETED, "Trip closed automatically",
                        TripMapper.title(t) + " was not completed in the app, so it was marked completed. "
                                + "Next time tap Start and Complete trip.", data);
            } else {
                t.setStatus(Trip.Status.CANCELLED);
                t.setCancellationReason("Expired: the departure time passed and the trip was not started");
            }
        }
        if (!stale.isEmpty()) {
            log.info("Closed {} trip(s) that were never started or completed", stale.size());
        }
        return stale.size();
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
    @Transactional
    public void expirePendingRequests() {
        Instant now = Instant.now();
        List<Booking> expired = bookings.findExpiredPending(now);
        for (Booking b : expired) {
            b.setStatus(Booking.Status.CANCELLED);
            b.setCancellationReason("The driver did not respond before departure");
            b.setCancelledAt(now);
            notifications.notify(b.getPassengerId(), NotificationService.BOOKING_EXPIRED, "Request expired",
                    "The driver did not respond to your request before departure.",
                    Map.of("bookingId", b.getId().toString(), "tripId", b.getTripId().toString()));
        }
        if (!expired.isEmpty()) {
            log.info("Expired {} unanswered booking request(s)", expired.size());
        }
    }
}
