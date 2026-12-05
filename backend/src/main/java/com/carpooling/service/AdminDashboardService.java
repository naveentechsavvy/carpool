package com.carpooling.service;

import com.carpooling.dto.AdminDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.entity.AuditLog;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Report;
import com.carpooling.entity.SosEvent;
import com.carpooling.entity.Trip;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.repository.AuditLogRepository;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.DriverVerificationRepository;
import com.carpooling.repository.PaymentRepository;
import com.carpooling.repository.ReportRepository;
import com.carpooling.repository.SosEventRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.repository.VehicleRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AdminDashboardService {

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final DriverVerificationRepository driverVerifications;
    private final VehicleRepository vehicles;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final ReportRepository reports;
    private final SosEventRepository sos;
    private final AuditLogRepository auditLogs;
    private final JdbcClient jdbc;
    private final com.carpooling.repository.WomenVerificationRepository womenVerifications;
    private final com.carpooling.repository.RideRequestRepository rideRequests;

    public AdminDashboardService(UserRepository users, UserProfileRepository profiles,
                                 DriverVerificationRepository driverVerifications, VehicleRepository vehicles,
                                 TripRepository trips, BookingRepository bookings, PaymentRepository payments,
                                 ReportRepository reports, SosEventRepository sos, AuditLogRepository auditLogs,
                                 JdbcClient jdbc, com.carpooling.repository.WomenVerificationRepository womenVerifications,
                                 com.carpooling.repository.RideRequestRepository rideRequests) {
        this.rideRequests = rideRequests;
        this.womenVerifications = womenVerifications;
        this.users = users;
        this.profiles = profiles;
        this.driverVerifications = driverVerifications;
        this.vehicles = vehicles;
        this.trips = trips;
        this.bookings = bookings;
        this.payments = payments;
        this.reports = reports;
        this.sos = sos;
        this.auditLogs = auditLogs;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public AdminDtos.StatsResponse stats() {
        Instant now = Instant.now();
        return new AdminDtos.StatsResponse(
                users.count(),
                users.countByStatus(User.Status.ACTIVE),
                users.countByStatus(User.Status.SUSPENDED),
                users.countByCreatedAtAfter(now.minus(Duration.ofDays(7))),
                driverVerifications.countByStatus(VerificationStatus.APPROVED),
                driverVerifications.countNeedingReview(),
                vehicles.countByVerificationStatus(VerificationStatus.PENDING),
                trips.countByStatusAndDepartureAtAfter(Trip.Status.PUBLISHED, now),
                trips.countByStatus(Trip.Status.COMPLETED),
                trips.countByStatus(Trip.Status.CANCELLED),
                bookings.countByStatus(Booking.Status.PENDING),
                bookings.countByStatus(Booking.Status.ACCEPTED),
                bookings.countByStatus(Booking.Status.COMPLETED),
                payments.totalPaid(),
                reports.countByStatus(Report.Status.OPEN),
                sos.countByStatus(SosEvent.Status.ACTIVE),
                womenVerifications.countByStatus(VerificationStatus.PENDING),
                rideRequests.countAllOpen(now));
    }

    /** Per-day counts (UTC days) for the last {@code days} days, for the dashboard charts. */
    @Transactional(readOnly = true)
    public AdminDtos.AnalyticsResponse analytics(int days) {
        int d = Math.max(1, Math.min(days, 90));
        var points = jdbc.sql("""
                        SELECT g.day::date AS day,
                               (SELECT count(*) FROM users u
                                 WHERE u.created_at >= g.day AND u.created_at < g.day + interval '1 day') AS new_users,
                               (SELECT count(*) FROM trips t
                                 WHERE t.created_at >= g.day AND t.created_at < g.day + interval '1 day') AS trips,
                               (SELECT count(*) FROM bookings b
                                 WHERE b.created_at >= g.day AND b.created_at < g.day + interval '1 day') AS bookings,
                               (SELECT coalesce(sum(p.amount), 0) FROM payments p
                                 WHERE p.paid_at >= g.day AND p.paid_at < g.day + interval '1 day'
                                   AND p.status IN ('PAID', 'REFUND_PENDING', 'REFUNDED')) AS paid
                          FROM generate_series(date_trunc('day', now() AT TIME ZONE 'UTC') - (:days - 1) * interval '1 day',
                                               date_trunc('day', now() AT TIME ZONE 'UTC'), interval '1 day') AS g(day)
                         ORDER BY g.day
                        """)
                .param("days", d)
                .query((rs, i) -> new AdminDtos.DailyPoint(rs.getDate("day").toLocalDate(), rs.getLong("new_users"),
                        rs.getLong("trips"), rs.getLong("bookings"), rs.getBigDecimal("paid")))
                .list();
        return new AdminDtos.AnalyticsResponse(d, points);
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<AdminDtos.AuditLogResponse> activity(int page, int size) {
        Page<AuditLog> result = auditLogs.findAllByOrderByCreatedAtDesc(PageRequest.of(page, size));
        Map<UUID, String> names = profiles.findByUserIdIn(result.getContent().stream()
                        .map(AuditLog::getActorId).filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(UserProfile::getUserId, UserProfile::getFullName));
        return CommonDtos.PageResponse.of(result, a -> new AdminDtos.AuditLogResponse(a.getId(), a.getActorId(),
                a.getActorId() == null ? "System" : names.getOrDefault(a.getActorId(), "Unknown"), a.getAction(),
                a.getTargetType(), a.getTargetId(), a.getDetails(), a.getCreatedAt()));
    }
}
