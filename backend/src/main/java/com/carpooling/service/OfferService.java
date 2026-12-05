package com.carpooling.service;

import com.carpooling.dto.OfferDtos;
import com.carpooling.dto.OfferDtos.DiscountType;
import com.carpooling.dto.OfferDtos.VehicleKind;
import com.carpooling.entity.Booking;
import com.carpooling.exception.ApiException;
import com.carpooling.repository.BookingRepository;
import com.carpooling.security.RateLimiter;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Offers (promo codes). The team creates codes in the admin portal; a passenger applies one to an accepted
 * booking before paying and is charged less. The platform covers the discount, so the driver still earns on
 * the full fare. A code is RESERVED on the booking until the payment succeeds, then USED; only USED codes
 * count towards the limits. The passenger always pays at least ₹1 (Razorpay's minimum).
 */
@Service
public class OfferService {

    private static final BigDecimal MIN_PAYABLE = BigDecimal.ONE;
    private static final List<String> PAID = List.of("PAID", "REFUND_PENDING", "REFUNDED");

    /** A promo code row. */
    record Promo(UUID id, String code, String title, String description, DiscountType type, BigDecimal value,
                 BigDecimal maxDiscount, BigDecimal minFare, boolean firstRideOnly, VehicleKind vehicleKind,
                 boolean showInApp, Instant startsAt, Instant endsAt, Integer maxUses, int perUserLimit,
                 boolean active, Instant createdAt) {
    }

    /** What the payment should charge: the discount (zero when no offer) and the redemption it came from. */
    public record PaymentQuote(BigDecimal discount, BigDecimal payable) {
    }

    private final JdbcClient jdbc;
    private final BookingRepository bookings;
    private final AuditService audit;
    private final RateLimiter rateLimiter;

    public OfferService(JdbcClient jdbc, BookingRepository bookings, AuditService audit, RateLimiter rateLimiter) {
        this.jdbc = jdbc;
        this.bookings = bookings;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
    }

    // ------------------------------------------------------------------ passenger: offers screen

    @Transactional(readOnly = true)
    public OfferDtos.OffersResponse offers(UUID userId) {
        List<OfferDtos.OfferResponse> list = new ArrayList<>();
        for (Promo p : jdbc.sql("""
                        SELECT * FROM promo_codes
                         WHERE active AND show_in_app
                           AND (starts_at IS NULL OR starts_at <= now()) AND (ends_at IS NULL OR ends_at > now())
                         ORDER BY ends_at NULLS LAST, created_at DESC
                        """).query(OfferService::map).list()) {
            OfferDtos.OfferResponse r = toResponse(p, userId);
            if (r.usesLeftForMe() > 0) {
                list.add(r); // offers the user has used up are not shown again
            }
        }
        Map<String, Object> saved = jdbc.sql("""
                        SELECT coalesce(sum(discount), 0) AS total, count(*) AS n
                          FROM promo_redemptions WHERE user_id = :u AND status = 'USED'
                        """).param("u", userId).query().singleRow();
        return new OfferDtos.OffersResponse(list, (BigDecimal) saved.get("total"), ((Number) saved.get("n")).intValue());
    }

    /** Looks up any code, including ones not listed in the app, and says whether the user can use it. */
    @Transactional(readOnly = true)
    public OfferDtos.OfferResponse check(UUID userId, String code) {
        rateLimiter.hit("offer-check:" + userId, 20, Duration.ofMinutes(10));
        return toResponse(findUsable(code), userId);
    }

    // ------------------------------------------------------------------ passenger: apply to a booking

    @Transactional(readOnly = true)
    public OfferDtos.AppliedOfferResponse applied(UUID userId, UUID bookingId) {
        Booking b = ownBooking(userId, bookingId);
        return jdbc.sql("""
                        SELECT r.discount, c.code, c.title FROM promo_redemptions r JOIN promo_codes c ON c.id = r.promo_id
                         WHERE r.booking_id = :b
                        """).param("b", bookingId)
                .query((rs, i) -> new OfferDtos.AppliedOfferResponse(rs.getString("code"), rs.getString("title"),
                        b.getTotalAmount(), rs.getBigDecimal("discount"),
                        b.getTotalAmount().subtract(rs.getBigDecimal("discount"))))
                .optional().orElse(null);
    }

    @Transactional
    public OfferDtos.AppliedOfferResponse apply(UUID userId, UUID bookingId, String code) {
        rateLimiter.hit("offer-apply:" + userId, 20, Duration.ofMinutes(10));
        Booking b = ownBooking(userId, bookingId);
        requirePayable(b);
        Promo p = findUsable(code);
        String reason = unavailableReason(p, userId, b.getTotalAmount(), vehicleKind(b), bookingId);
        if (reason != null) {
            throw ApiException.badRequest("OFFER_NOT_AVAILABLE", reason);
        }
        BigDecimal discount = discountFor(p, b.getTotalAmount());
        if (discount.signum() <= 0) {
            throw ApiException.badRequest("OFFER_NOT_AVAILABLE", "This offer doesn't reduce the price of this ride");
        }
        jdbc.sql("DELETE FROM promo_redemptions WHERE booking_id = :b AND status = 'RESERVED'").param("b", bookingId).update();
        jdbc.sql("""
                        INSERT INTO promo_redemptions (id, promo_id, user_id, booking_id, discount)
                        VALUES (:id, :p, :u, :b, :d)
                        """)
                .param("id", UUID.randomUUID()).param("p", p.id()).param("u", userId).param("b", bookingId)
                .param("d", discount).update();
        return new OfferDtos.AppliedOfferResponse(p.code(), p.title(), b.getTotalAmount(), discount,
                b.getTotalAmount().subtract(discount));
    }

    @Transactional
    public void remove(UUID userId, UUID bookingId) {
        Booking b = ownBooking(userId, bookingId);
        requirePayable(b);
        jdbc.sql("DELETE FROM promo_redemptions WHERE booking_id = :b AND status = 'RESERVED'").param("b", bookingId).update();
    }

    // ------------------------------------------------------------------ used by PaymentService

    /**
     * The discount to charge for this booking now. The applied code is checked again (it may have expired or
     * run out since it was applied); if it no longer works it is removed and the passenger is told before
     * any money moves.
     */
    @Transactional(noRollbackFor = ApiException.class) // keep the removal of a code that no longer works
    public PaymentQuote quote(Booking b) {
        Map<String, Object> row = jdbc.sql("SELECT promo_id, discount FROM promo_redemptions WHERE booking_id = :b AND status = 'RESERVED'")
                .param("b", b.getId()).query().listOfRows().stream().findFirst().orElse(null);
        if (row == null) {
            return new PaymentQuote(BigDecimal.ZERO, b.getTotalAmount());
        }
        Promo p = jdbc.sql("SELECT * FROM promo_codes WHERE id = :id").param("id", row.get("promo_id"))
                .query(OfferService::map).optional().orElse(null);
        String reason = p == null ? "This offer has ended"
                : unavailableReason(p, b.getPassengerId(), b.getTotalAmount(), vehicleKind(b), b.getId());
        BigDecimal discount = p == null ? BigDecimal.ZERO : discountFor(p, b.getTotalAmount());
        if (reason != null || discount.signum() <= 0) {
            jdbc.sql("DELETE FROM promo_redemptions WHERE booking_id = :b AND status = 'RESERVED'").param("b", b.getId()).update();
            throw ApiException.conflict("OFFER_REMOVED",
                    (reason == null ? "This offer no longer applies" : reason) + ". It was removed; please check the price and pay again.");
        }
        if (discount.compareTo((BigDecimal) row.get("discount")) != 0) {
            jdbc.sql("UPDATE promo_redemptions SET discount = :d WHERE booking_id = :b").param("d", discount)
                    .param("b", b.getId()).update();
        }
        return new PaymentQuote(discount, b.getTotalAmount().subtract(discount));
    }

    /** The payment for this booking succeeded: the reserved code now counts as used. */
    @Transactional
    public void markUsed(UUID bookingId, UUID paymentId) {
        jdbc.sql("""
                        UPDATE promo_redemptions SET status = 'USED', payment_id = :p, used_at = now()
                         WHERE booking_id = :b AND status = 'RESERVED'
                        """).param("p", paymentId).param("b", bookingId).update();
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public List<OfferDtos.PromoRow> adminList() {
        return jdbc.sql("""
                        SELECT c.*, coalesce(u.used, 0) AS used, coalesce(u.total, 0) AS total_discount
                          FROM promo_codes c
                          LEFT JOIN (SELECT promo_id, count(*) AS used, sum(discount) AS total FROM promo_redemptions
                                      WHERE status = 'USED' GROUP BY promo_id) u ON u.promo_id = c.id
                         ORDER BY c.created_at DESC
                        """)
                .query((rs, i) -> {
                    Promo p = map(rs, i);
                    return new OfferDtos.PromoRow(p.id(), p.code(), p.title(), p.description(), p.type(), p.value(),
                            p.maxDiscount(), p.minFare(), p.firstRideOnly(), p.vehicleKind(), p.showInApp(),
                            p.startsAt(), p.endsAt(), p.maxUses(), p.perUserLimit(), p.active(), rs.getInt("used"),
                            rs.getBigDecimal("total_discount"), p.createdAt());
                }).list();
    }

    @Transactional
    public OfferDtos.PromoRow create(UUID adminId, OfferDtos.PromoRequest req) {
        validate(req);
        String code = normalize(req.code());
        if (jdbc.sql("SELECT count(*) FROM promo_codes WHERE code = :c").param("c", code).query(Long.class).single() > 0) {
            throw ApiException.conflict("CODE_TAKEN", "An offer with this code already exists");
        }
        UUID id = UUID.randomUUID();
        bind(jdbc.sql("""
                        INSERT INTO promo_codes (id, code, title, description, discount_type, discount_value, max_discount,
                                                 min_fare, first_ride_only, vehicle_kind, show_in_app, starts_at, ends_at,
                                                 max_uses, per_user_limit, active, created_by)
                        VALUES (:id, :code, :title, :description, :type, :value, :maxDiscount, :minFare, :firstRideOnly,
                                :vehicleKind, :showInApp, :startsAt, :endsAt, :maxUses, :perUserLimit, :active, :admin)
                        """), req).param("id", id).param("code", code).param("admin", adminId).update();
        audit.record(adminId, "OFFER_CREATED", "PROMO_CODE", id, code);
        return row(id);
    }

    /** Edits everything except the code itself (people may already have it). */
    @Transactional
    public OfferDtos.PromoRow update(UUID adminId, UUID id, OfferDtos.PromoRequest req) {
        validate(req);
        int n = bind(jdbc.sql("""
                        UPDATE promo_codes SET title = :title, description = :description, discount_type = :type,
                               discount_value = :value, max_discount = :maxDiscount, min_fare = :minFare,
                               first_ride_only = :firstRideOnly, vehicle_kind = :vehicleKind, show_in_app = :showInApp,
                               starts_at = :startsAt, ends_at = :endsAt, max_uses = :maxUses,
                               per_user_limit = :perUserLimit, active = :active, updated_at = now()
                         WHERE id = :id
                        """), req).param("id", id).update();
        if (n == 0) {
            throw ApiException.notFound("Offer");
        }
        audit.record(adminId, "OFFER_UPDATED", "PROMO_CODE", id, null);
        return row(id);
    }

    @Transactional
    public OfferDtos.PromoRow setActive(UUID adminId, UUID id, boolean active) {
        if (jdbc.sql("UPDATE promo_codes SET active = :a, updated_at = now() WHERE id = :id").param("a", active)
                    .param("id", id).update() == 0) {
            throw ApiException.notFound("Offer");
        }
        audit.record(adminId, active ? "OFFER_RESUMED" : "OFFER_PAUSED", "PROMO_CODE", id, null);
        return row(id);
    }

    private OfferDtos.PromoRow row(UUID id) {
        return adminList().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow(() -> ApiException.notFound("Offer"));
    }

    private static void validate(OfferDtos.PromoRequest req) {
        if (req.discountType() == DiscountType.PERCENT && req.discountValue().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw ApiException.badRequest("INVALID_OFFER", "A percentage discount can be at most 100");
        }
        if (req.startsAt() != null && req.endsAt() != null && !req.startsAt().isBefore(req.endsAt())) {
            throw ApiException.badRequest("INVALID_OFFER", "The offer must end after it starts");
        }
    }

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec s, OfferDtos.PromoRequest r) {
        return s.param("title", r.title().trim())
                .param("description", r.description() == null || r.description().isBlank() ? null : r.description().trim())
                .param("type", r.discountType().name())
                .param("value", r.discountValue())
                .param("maxDiscount", r.discountType() == DiscountType.PERCENT ? r.maxDiscount() : null)
                .param("minFare", r.minFare() == null ? BigDecimal.ZERO : r.minFare())
                .param("firstRideOnly", r.firstRideOnlyOrDefault())
                .param("vehicleKind", (r.vehicleKind() == null ? VehicleKind.ANY : r.vehicleKind()).name())
                .param("showInApp", r.showInAppOrDefault())
                .param("startsAt", r.startsAt() == null ? null : Timestamp.from(r.startsAt()))
                .param("endsAt", r.endsAt() == null ? null : Timestamp.from(r.endsAt()))
                .param("maxUses", r.maxUses())
                .param("perUserLimit", r.perUserLimit() == null ? 1 : r.perUserLimit())
                .param("active", r.activeOrDefault());
    }

    // ------------------------------------------------------------------ rules

    private Promo findUsable(String code) {
        return jdbc.sql("SELECT * FROM promo_codes WHERE code = :c").param("c", normalize(code))
                .query(OfferService::map).optional()
                .orElseThrow(() -> ApiException.badRequest("OFFER_NOT_FOUND", "We couldn't find that code. Please check the spelling."));
    }

    /**
     * Why this user can't use the code (null when they can). {@code fare} and {@code kind} are null when there
     * is no booking yet (the Offers screen).
     */
    String unavailableReason(Promo p, UUID userId, BigDecimal fare, VehicleKind kind, UUID bookingId) {
        Instant now = Instant.now();
        if (!p.active() || (p.endsAt() != null && !p.endsAt().isAfter(now))) {
            return "This offer has ended";
        }
        if (p.startsAt() != null && p.startsAt().isAfter(now)) {
            return "This offer starts on " + p.startsAt().toString().substring(0, 10);
        }
        if (p.maxUses() != null && usedTotal(p.id()) >= p.maxUses()) {
            return "This offer has been fully claimed";
        }
        if (usedBy(p.id(), userId) >= p.perUserLimit()) {
            return p.perUserLimit() == 1 ? "You have already used this offer" : "You have used this offer the maximum number of times";
        }
        if (p.firstRideOnly() && hasRiddenBefore(userId, bookingId)) {
            return "This offer is for your first ride only";
        }
        if (kind != null && p.vehicleKind() != VehicleKind.ANY && p.vehicleKind() != kind) {
            return p.vehicleKind() == VehicleKind.BIKE ? "This offer is for bike rides only" : "This offer is for car rides only";
        }
        if (fare != null && fare.compareTo(p.minFare()) < 0) {
            return "This offer needs a fare of at least ₹" + p.minFare().stripTrailingZeros().toPlainString();
        }
        return null;
    }

    /** The saving on {@code fare}; always leaves at least ₹1 to pay. */
    static BigDecimal discountFor(Promo p, BigDecimal fare) {
        BigDecimal d = p.type() == DiscountType.PERCENT
                ? fare.multiply(p.value()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : p.value();
        if (p.type() == DiscountType.PERCENT && p.maxDiscount() != null) {
            d = d.min(p.maxDiscount());
        }
        d = d.min(fare.subtract(MIN_PAYABLE));
        return d.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private OfferDtos.OfferResponse toResponse(Promo p, UUID userId) {
        String reason = unavailableReason(p, userId, null, null, null);
        int left = Math.max(0, p.perUserLimit() - usedBy(p.id(), userId));
        return new OfferDtos.OfferResponse(p.id(), p.code(), p.title(), p.description(), p.type(), p.value(),
                p.maxDiscount(), p.minFare(), p.firstRideOnly(), p.vehicleKind(), p.endsAt(), left, reason == null, reason);
    }

    private long usedTotal(UUID promoId) {
        return jdbc.sql("SELECT count(*) FROM promo_redemptions WHERE promo_id = :p AND status = 'USED'")
                .param("p", promoId).query(Long.class).single();
    }

    private int usedBy(UUID promoId, UUID userId) {
        return jdbc.sql("SELECT count(*) FROM promo_redemptions WHERE promo_id = :p AND user_id = :u AND status = 'USED'")
                .param("p", promoId).param("u", userId).query(Long.class).single().intValue();
    }

    /** Completed or paid for a ride as a passenger (other than this booking). */
    private boolean hasRiddenBefore(UUID userId, UUID bookingId) {
        UUID exclude = bookingId == null ? new UUID(0, 0) : bookingId;
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM bookings WHERE passenger_id = :u AND status = 'COMPLETED' AND id <> :b)
                            OR EXISTS (SELECT 1 FROM payments WHERE payer_id = :u AND status IN (:paid) AND booking_id <> :b)
                        """).param("u", userId).param("b", exclude).param("paid", PAID)
                .query(Boolean.class).single();
    }

    private VehicleKind vehicleKind(Booking b) {
        String kind = jdbc.sql("SELECT vehicle_kind FROM trips WHERE id = :t").param("t", b.getTripId())
                .query(String.class).optional().orElse("CAR");
        return "BIKE".equals(kind) ? VehicleKind.BIKE : VehicleKind.CAR;
    }

    private Booking ownBooking(UUID userId, UUID bookingId) {
        Booking b = bookings.findById(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!b.getPassengerId().equals(userId)) {
            throw ApiException.notFound("Booking");
        }
        return b;
    }

    private void requirePayable(Booking b) {
        if (b.getStatus() != Booking.Status.ACCEPTED) {
            throw ApiException.conflict("BOOKING_NOT_ACCEPTED", "You can use an offer once the driver has accepted your booking");
        }
        boolean paid = jdbc.sql("SELECT EXISTS (SELECT 1 FROM payments WHERE booking_id = :b AND status IN (:paid))")
                .param("b", b.getId()).param("paid", PAID).query(Boolean.class).single();
        if (paid) {
            throw ApiException.conflict("ALREADY_PAID", "This booking is already paid");
        }
    }

    private static String normalize(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static Promo map(ResultSet rs, int i) throws SQLException {
        Timestamp starts = rs.getTimestamp("starts_at");
        Timestamp ends = rs.getTimestamp("ends_at");
        int maxUses = rs.getInt("max_uses");
        Integer max = rs.wasNull() ? null : maxUses;
        return new Promo(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("title"),
                rs.getString("description"), DiscountType.valueOf(rs.getString("discount_type")),
                rs.getBigDecimal("discount_value"), rs.getBigDecimal("max_discount"), rs.getBigDecimal("min_fare"),
                rs.getBoolean("first_ride_only"), VehicleKind.valueOf(rs.getString("vehicle_kind")),
                rs.getBoolean("show_in_app"), starts == null ? null : starts.toInstant(),
                ends == null ? null : ends.toInstant(), max, rs.getInt("per_user_limit"), rs.getBoolean("active"),
                rs.getTimestamp("created_at").toInstant());
    }
}
