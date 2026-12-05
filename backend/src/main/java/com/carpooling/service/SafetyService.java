package com.carpooling.service;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.SafetyDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Report;
import com.carpooling.entity.SosEvent;
import com.carpooling.entity.Trip;
import com.carpooling.entity.User;
import com.carpooling.entity.UserBlock;
import com.carpooling.entity.UserProfile;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.TripMapper;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.ReportRepository;
import com.carpooling.repository.SosEventRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserBlockRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.repository.VehicleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Reports, blocking and the SOS alert. */
@Service
public class SafetyService {

    static final String EMERGENCY_NUMBER = "112";
    static final int MAX_REPORTS_PER_DAY = 10;

    private final ReportRepository reports;
    private final UserBlockRepository blocks;
    private final SosEventRepository sos;
    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final VehicleRepository vehicles;
    private final EmergencyContactService contacts;
    private final NotificationService notifications;
    private final AuditService audit;
    private final UserMapper userMapper;

    public SafetyService(ReportRepository reports, UserBlockRepository blocks, SosEventRepository sos,
                         UserRepository users, UserProfileRepository profiles, TripRepository trips,
                         BookingRepository bookings, VehicleRepository vehicles, EmergencyContactService contacts,
                         NotificationService notifications, AuditService audit, UserMapper userMapper) {
        this.reports = reports;
        this.blocks = blocks;
        this.sos = sos;
        this.users = users;
        this.profiles = profiles;
        this.trips = trips;
        this.bookings = bookings;
        this.vehicles = vehicles;
        this.contacts = contacts;
        this.notifications = notifications;
        this.audit = audit;
        this.userMapper = userMapper;
    }

    // ---------------------------------------------------------------- reports

    @Transactional
    public SafetyDtos.ReportResponse report(UUID reporterId, SafetyDtos.ReportRequest req) {
        if (reporterId.equals(req.reportedUserId())) {
            throw ApiException.badRequest("SELF_REPORT", "You can't report yourself");
        }
        if (!users.existsById(req.reportedUserId())) {
            throw ApiException.notFound("User");
        }
        if (req.tripId() != null && !trips.existsById(req.tripId())) {
            throw ApiException.notFound("Trip");
        }
        if (reports.countByReporterIdAndCreatedAtAfter(reporterId, Instant.now().minus(Duration.ofDays(1))) >= MAX_REPORTS_PER_DAY) {
            throw ApiException.tooManyRequests();
        }
        Report r = reports.saveAndFlush(new Report(reporterId, req.reportedUserId(), req.tripId(), req.category(),
                req.description().trim()));
        audit.record(reporterId, "USER_REPORTED", "USER", req.reportedUserId(), req.category().name());
        return toResponse(r);
    }

    @Transactional(readOnly = true)
    public List<SafetyDtos.ReportResponse> myReports(UUID reporterId) {
        return reports.findByReporterIdOrderByCreatedAtDesc(reporterId).stream().map(this::toResponse).toList();
    }

    public SafetyDtos.ReportResponse toResponse(Report r) {
        Map<UUID, CommonDtos.UserSummary> s = userMapper.summaries(List.of(r.getReporterId(), r.getReportedUserId()));
        return new SafetyDtos.ReportResponse(r.getId(), s.get(r.getReporterId()), s.get(r.getReportedUserId()),
                r.getTripId(), r.getCategory(), r.getDescription(), r.getStatus(), r.getAdminNotes(), r.getCreatedAt(),
                r.getResolvedAt());
    }

    // ---------------------------------------------------------------- blocks

    @Transactional
    public void block(UUID blockerId, UUID blockedId) {
        if (blockerId.equals(blockedId)) {
            throw ApiException.badRequest("SELF_BLOCK", "You can't block yourself");
        }
        if (!users.existsById(blockedId)) {
            throw ApiException.notFound("User");
        }
        UserBlock.Key key = new UserBlock.Key(blockerId, blockedId);
        if (!blocks.existsById(key)) {
            blocks.save(new UserBlock(blockerId, blockedId));
        }
    }

    @Transactional
    public void unblock(UUID blockerId, UUID blockedId) {
        blocks.deleteById(new UserBlock.Key(blockerId, blockedId));
    }

    @Transactional(readOnly = true)
    public List<SafetyDtos.BlockedUserResponse> blocked(UUID blockerId) {
        List<UserBlock> list = blocks.findByBlocker(blockerId);
        Map<UUID, CommonDtos.UserSummary> s = userMapper.summaries(list.stream().map(b -> b.getId().blockedId()).toList());
        return list.stream().map(b -> new SafetyDtos.BlockedUserResponse(s.get(b.getId().blockedId()), b.getCreatedAt()))
                .toList();
    }

    // ---------------------------------------------------------------- SOS

    /**
     * Records an SOS alert and notifies every platform admin immediately. Returns the emergency
     * number and the user's emergency contacts with a ready-to-send message; the app lets the user
     * call 112 and send that message from their own phone.
     */
    @Transactional
    public SafetyDtos.SosResponse sos(UUID userId, SafetyDtos.SosRequest req) {
        Trip trip = null;
        if (req.tripId() != null) {
            trip = trips.findById(req.tripId()).orElseThrow(() -> ApiException.notFound("Trip"));
            boolean participant = trip.getDriverId().equals(userId) || bookings.findByTripIdAndStatusIn(trip.getId(),
                    List.of(Booking.Status.ACCEPTED, Booking.Status.COMPLETED)).stream()
                    .anyMatch(b -> b.getPassengerId().equals(userId));
            if (!participant) {
                throw ApiException.forbidden("You are not part of this trip");
            }
        }
        SosEvent event = sos.saveAndFlush(new SosEvent(userId, req.tripId(), req.lat(), req.lng(),
                AuthService.blankToNull(req.message())));
        String name = profiles.findById(userId).map(UserProfile::getFullName).orElse("A user");
        audit.record(userId, "SOS_TRIGGERED", "SOS", event.getId(), req.tripId() == null ? null : "trip " + req.tripId());
        for (User admin : users.findByRoleAndStatus(User.Role.ADMIN, User.Status.ACTIVE)) {
            notifications.notify(admin.getId(), NotificationService.SOS_ALERT, "SOS alert",
                    name + " triggered an SOS alert. Check the admin dashboard now.",
                    Map.of("sosId", event.getId().toString()));
        }

        StringBuilder share = new StringBuilder("SOS: ").append(name).append(" needs help.");
        if (req.lat() != null && req.lng() != null) {
            share.append(String.format(Locale.ROOT, " Location: https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=17/%.6f/%.6f",
                    req.lat(), req.lng(), req.lat(), req.lng()));
        }
        if (trip != null) {
            share.append(" Trip: ").append(TripMapper.title(trip));
            Trip t = trip;
            vehicles.findById(trip.getVehicleId()).ifPresent(v -> share.append(". Vehicle: ").append(v.getColor())
                    .append(' ').append(v.getMake()).append(' ').append(v.getModel()).append(", ")
                    .append(v.getRegistrationNumber()));
            String driverName = profiles.findById(t.getDriverId()).map(UserProfile::getFullName).orElse("");
            share.append(". Driver: ").append(driverName);
        }
        share.append('.');
        return new SafetyDtos.SosResponse(event.getId(), EMERGENCY_NUMBER, contacts.list(userId), share.toString());
    }

    public SafetyDtos.SosEventResponse toResponse(SosEvent e) {
        String phone = users.findById(e.getUserId()).map(User::getPhone).orElse(null);
        return new SafetyDtos.SosEventResponse(e.getId(), userMapper.summary(e.getUserId()), phone, e.getTripId(),
                e.getLat(), e.getLng(), e.getMessage(), e.getStatus(), e.getCreatedAt(), e.getResolvedAt());
    }
}
