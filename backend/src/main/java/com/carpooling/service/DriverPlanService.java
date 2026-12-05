package com.carpooling.service;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.PaymentDtos;
import com.carpooling.dto.PlanDtos;
import com.carpooling.entity.User;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.RazorpayClient;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Driver plans. Passengers never subscribe. A driver's first N completed rides (rides with at least one
 * completed passenger) are free: they keep 100% of what passengers paid. After that, drivers without an
 * active subscription pay a commission on each paid booking; subscribed drivers keep 100%.
 *
 * <p>Earnings are worked out when a trip completes (one row per paid booking). The admin pays drivers
 * (weekly, by UPI) and records each payout. Subscriptions are prepaid (no auto-debit) and paid with
 * Razorpay like rides; a renewal starts when the current period ends. Every number is a platform setting.
 */
@Service
public class DriverPlanService {

    private static final Logger log = LoggerFactory.getLogger(DriverPlanService.class);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy").withZone(IST);

    /** Published when a trip is completed (by the driver or automatically). */
    public record TripCompletedEvent(UUID tripId) {
    }

    private final JdbcClient jdbc;
    private final RazorpayClient razorpay;
    private final NotificationService notifications;
    private final UserRepository users;
    private final UserMapper userMapper;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public DriverPlanService(JdbcClient jdbc, RazorpayClient razorpay, NotificationService notifications,
                             UserRepository users, UserMapper userMapper, AuditService audit,
                             PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.razorpay = razorpay;
        this.notifications = notifications;
        this.users = users;
        this.userMapper = userMapper;
        this.audit = audit;
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // ------------------------------------------------------------------ settings

    public PlanDtos.PlanSettings settings() {
        Map<String, String> s = new HashMap<>();
        jdbc.sql("SELECT key, value FROM platform_settings WHERE key LIKE 'driver.%'")
                .query((rs, i) -> s.put(rs.getString("key"), rs.getString("value"))).list();
        return new PlanDtos.PlanSettings(
                Integer.parseInt(s.getOrDefault("driver.free_rides", "25")),
                new BigDecimal(s.getOrDefault("driver.commission_percent", "10")),
                new BigDecimal(s.getOrDefault("driver.price_monthly", "99")),
                new BigDecimal(s.getOrDefault("driver.price_yearly", "999")),
                Integer.parseInt(s.getOrDefault("driver.referral_bonus_rides", "10")),
                new BigDecimal(s.getOrDefault("driver.bike_price_monthly", "49")),
                new BigDecimal(s.getOrDefault("driver.bike_price_yearly", "499")),
                Integer.parseInt(s.getOrDefault("driver.bike_max_km", "60")),
                new BigDecimal(s.getOrDefault("driver.bike_max_price_per_km", "3")));
    }

    /** Limits for bike rides: the longest ride and the highest price per km. */
    public record BikeRules(int maxKm, BigDecimal maxPricePerKm) {
    }

    public BikeRules bikeRules() {
        PlanDtos.PlanSettings s = settings();
        return new BikeRules(s.bikeMaxKm(), s.bikeMaxPricePerKm());
    }

    /** Rides only bikes (an approved bike and no approved car): gets the cheaper bike plan prices. */
    boolean bikeRider(UUID driverId) {
        return jdbc.sql("""
                        SELECT bool_or(vehicle_type = 'BIKE') AND NOT bool_or(vehicle_type <> 'BIKE')
                          FROM vehicles WHERE owner_id = :d AND active AND verification_status = 'APPROVED'
                        """)
                .param("d", driverId).query(Boolean.class).optional().map(Boolean.TRUE::equals).orElse(false);
    }

    /** Extra free rides earned through referrals (as the one who invited, or as the invited friend). */
    int bonusRides(UUID userId) {
        return jdbc.sql("""
                        SELECT coalesce((SELECT sum(referrer_rides) FROM referrals WHERE referrer_id = :u AND status = 'REWARDED'), 0)
                             + coalesce((SELECT sum(referred_rides) FROM referrals WHERE referred_id = :u AND status = 'REWARDED'), 0)
                        """)
                .param("u", userId).query(Integer.class).single();
    }

    public PlanDtos.PlanSettings updateSettings(UUID adminId, PlanDtos.PlanSettings in) {
        tx.executeWithoutResult(st -> {
            put("driver.free_rides", String.valueOf(in.freeRides()), adminId);
            put("driver.commission_percent", in.commissionPercent().stripTrailingZeros().toPlainString(), adminId);
            put("driver.price_monthly", in.priceMonthly().stripTrailingZeros().toPlainString(), adminId);
            put("driver.price_yearly", in.priceYearly().stripTrailingZeros().toPlainString(), adminId);
            if (in.referralBonusRides() != null) {
                put("driver.referral_bonus_rides", String.valueOf(in.referralBonusRides()), adminId);
            }
            if (in.bikePriceMonthly() != null) {
                put("driver.bike_price_monthly", in.bikePriceMonthly().stripTrailingZeros().toPlainString(), adminId);
            }
            if (in.bikePriceYearly() != null) {
                put("driver.bike_price_yearly", in.bikePriceYearly().stripTrailingZeros().toPlainString(), adminId);
            }
            if (in.bikeMaxKm() != null) {
                put("driver.bike_max_km", String.valueOf(in.bikeMaxKm()), adminId);
            }
            if (in.bikeMaxPricePerKm() != null) {
                put("driver.bike_max_price_per_km", in.bikeMaxPricePerKm().stripTrailingZeros().toPlainString(), adminId);
            }
            audit.record(adminId, "PLAN_SETTINGS_UPDATED", "SETTINGS", "driver",
                    "free=" + in.freeRides() + ", commission=" + in.commissionPercent() + "%, monthly=" + in.priceMonthly()
                            + ", yearly=" + in.priceYearly());
        });
        return settings();
    }

    private void put(String key, String value, UUID adminId) {
        jdbc.sql("""
                        INSERT INTO platform_settings (key, value, updated_by, updated_at) VALUES (:k, :v, :u, now())
                        ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_by = EXCLUDED.updated_by, updated_at = now()
                        """)
                .param("k", key).param("v", value).param("u", adminId).update();
    }

    // ------------------------------------------------------------------ driver: plan status

    /** Completed rides that carried at least one passenger. */
    long completedRides(UUID driverId) {
        return jdbc.sql("""
                        SELECT count(*) FROM trips t
                         WHERE t.driver_id = :d AND t.status = 'COMPLETED'
                           AND EXISTS (SELECT 1 FROM bookings b WHERE b.trip_id = t.id AND b.status = 'COMPLETED')
                        """)
                .param("d", driverId).query(Long.class).single();
    }

    /** End of the driver's active subscription at {@code at}, or null when not subscribed then. */
    Instant subscribedUntil(UUID driverId, Instant at) {
        return jdbc.sql("""
                        SELECT max(ends_at) FROM driver_subscriptions
                         WHERE driver_id = :d AND status = 'ACTIVE' AND starts_at <= :at AND ends_at > :at
                        """)
                .param("d", driverId).param("at", Timestamp.from(at))
                .query((rs, i) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant())
                .optional().orElse(null);
    }

    /** End of the last paid-up period (now or in the future), for renewals. */
    private Instant latestEnd(UUID driverId) {
        return jdbc.sql("SELECT max(ends_at) FROM driver_subscriptions WHERE driver_id = :d AND status = 'ACTIVE' AND ends_at > now()")
                .param("d", driverId)
                .query((rs, i) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant())
                .optional().orElse(null);
    }

    public PlanDtos.DriverPlanResponse plan(UUID driverId) {
        PlanDtos.PlanSettings s = settings();
        long done = completedRides(driverId);
        int bonus = bonusRides(driverId);
        int allowance = s.freeRides() + bonus;
        Instant until = latestEnd(driverId);
        boolean subscribedNow = subscribedUntil(driverId, Instant.now()) != null;
        boolean free = done < allowance;
        BigDecimal now = free || subscribedNow ? BigDecimal.ZERO : s.commissionPercent();
        Map<String, BigDecimal> sums = new HashMap<>();
        jdbc.sql("SELECT status, coalesce(sum(net), 0) AS total FROM driver_earnings WHERE driver_id = :d GROUP BY status")
                .param("d", driverId).query((rs, i) -> sums.put(rs.getString("status"), rs.getBigDecimal("total"))).list();
        BigDecimal pending = sums.getOrDefault("PENDING", BigDecimal.ZERO);
        BigDecimal paid = sums.getOrDefault("PAID_OUT", BigDecimal.ZERO);
        Map<String, Object> payout = payoutRow(driverId);
        boolean bike = bikeRider(driverId);
        return new PlanDtos.DriverPlanResponse(allowance, bonus, done, Math.max(0, allowance - done), subscribedNow,
                until, now, s.commissionPercent(), bike ? s.bikePriceMonthly() : s.priceMonthly(),
                bike ? s.bikePriceYearly() : s.priceYearly(), razorpay.isEnabled(),
                pending, paid, pending.add(paid), (String) payout.get("upi_id"), (String) payout.get("account_name"), bike);
    }

    private Map<String, Object> payoutRow(UUID driverId) {
        return jdbc.sql("SELECT upi_id, account_name FROM driver_payout_details WHERE driver_id = :d")
                .param("d", driverId).query().listOfRows().stream().findFirst().orElse(Map.of());
    }

    public CommonDtos.PageResponse<PlanDtos.EarningResponse> earnings(UUID driverId, int page, int size) {
        List<PlanDtos.EarningResponse> items = jdbc.sql("""
                        SELECT e.*, t.origin_address, t.destination_address, t.departure_at
                          FROM driver_earnings e JOIN trips t ON t.id = e.trip_id
                         WHERE e.driver_id = :d ORDER BY e.created_at DESC LIMIT :l OFFSET :o
                        """)
                .param("d", driverId).param("l", size).param("o", page * size)
                .query((rs, i) -> new PlanDtos.EarningResponse(rs.getObject("id", UUID.class),
                        rs.getObject("trip_id", UUID.class),
                        shortName(rs.getString("origin_address")) + " → " + shortName(rs.getString("destination_address")),
                        rs.getTimestamp("departure_at").toInstant(), rs.getBigDecimal("gross"),
                        rs.getBigDecimal("commission_percent"), rs.getBigDecimal("commission"), rs.getBigDecimal("net"),
                        rs.getString("reason"), rs.getString("status"), rs.getTimestamp("created_at").toInstant()))
                .list();
        long total = jdbc.sql("SELECT count(*) FROM driver_earnings WHERE driver_id = :d").param("d", driverId)
                .query(Long.class).single();
        return CommonDtos.PageResponse.of(items, page, size, total);
    }

    public void savePayoutDetails(UUID driverId, PlanDtos.PayoutDetailsRequest req) {
        jdbc.sql("""
                        INSERT INTO driver_payout_details (driver_id, upi_id, account_name, updated_at) VALUES (:d, :u, :n, now())
                        ON CONFLICT (driver_id) DO UPDATE SET upi_id = EXCLUDED.upi_id, account_name = EXCLUDED.account_name, updated_at = now()
                        """)
                .param("d", driverId).param("u", req.upiId().trim()).param("n", req.accountName().trim()).update();
    }

    // ------------------------------------------------------------------ driver: subscribe

    public PaymentDtos.CheckoutOrderResponse subscribe(UUID driverId, PlanDtos.Plan plan) {
        if (!razorpay.isEnabled()) {
            throw ApiException.unavailable("PAYMENTS_DISABLED", "Online payments are not set up yet. Please try again later.");
        }
        User user = users.findById(driverId).orElseThrow(() -> ApiException.notFound("User"));
        PlanDtos.PlanSettings s = settings();
        boolean bike = bikeRider(driverId);
        BigDecimal price = plan == PlanDtos.Plan.YEARLY
                ? (bike ? s.bikePriceYearly() : s.priceYearly())
                : (bike ? s.bikePriceMonthly() : s.priceMonthly());
        UUID id = UUID.randomUUID();
        RazorpayClient.Order order = razorpay.createOrder(PaymentService.toPaise(price), "INR",
                "sub_" + id.toString().substring(0, 30), Map.of("driver_id", driverId.toString(), "plan", plan.name()));
        jdbc.sql("""
                        INSERT INTO driver_subscriptions (id, driver_id, plan, amount, status, provider_order_id)
                        VALUES (:id, :d, :p, :a, 'PENDING', :o)
                        """)
                .param("id", id).param("d", driverId).param("p", plan.name()).param("a", price).param("o", order.id())
                .update();
        return new PaymentDtos.CheckoutOrderResponse(id, order.id(), razorpay.keyId(), PaymentService.toPaise(price), "INR",
                "Carpooling App", (bike ? "Bike plan: " : "Driver plan: ") + (plan == PlanDtos.Plan.YEARLY ? "1 year" : "1 month"),
                user.getPhone(), user.getEmail());
    }

    /** After Razorpay Checkout succeeds in the app; the signature proves the payment is genuine. */
    public PlanDtos.DriverPlanResponse verify(UUID driverId, PaymentDtos.VerifyPaymentRequest req) {
        UUID owner = jdbc.sql("SELECT driver_id FROM driver_subscriptions WHERE provider_order_id = :o")
                .param("o", req.razorpayOrderId()).query(UUID.class).optional()
                .orElseThrow(() -> ApiException.notFound("Subscription"));
        if (!owner.equals(driverId)) {
            throw ApiException.notFound("Subscription");
        }
        if (!razorpay.verifyPaymentSignature(req.razorpayOrderId(), req.razorpayPaymentId(), req.razorpaySignature())) {
            throw ApiException.badRequest("INVALID_SIGNATURE", "Payment could not be verified");
        }
        activateOrder(req.razorpayOrderId(), req.razorpayPaymentId());
        return plan(driverId);
    }

    /**
     * Turns a paid order into an active period. Safe to call twice (app + webhook). Returns false when the
     * order isn't a subscription (the caller then treats it as something else).
     */
    public boolean activateOrder(String orderId, String paymentId) {
        Boolean done = tx.execute(st -> {
            Map<String, Object> row = jdbc.sql("""
                            SELECT id, driver_id, plan, status FROM driver_subscriptions WHERE provider_order_id = :o FOR UPDATE
                            """)
                    .param("o", orderId).query().listOfRows().stream().findFirst().orElse(null);
            if (row == null) {
                return false;
            }
            if ("ACTIVE".equals(row.get("status"))) {
                return true;
            }
            UUID driverId = (UUID) row.get("driver_id");
            Instant start = latestEnd(driverId);
            if (start == null || start.isBefore(Instant.now())) {
                start = Instant.now();
            }
            ZonedDateTime s = start.atZone(IST);
            Instant end = ("YEARLY".equals(row.get("plan")) ? s.plusYears(1) : s.plusMonths(1)).toInstant();
            jdbc.sql("""
                            UPDATE driver_subscriptions SET status = 'ACTIVE', starts_at = :s, ends_at = :e,
                                   provider_payment_id = :p, updated_at = now() WHERE id = :id
                            """)
                    .param("s", Timestamp.from(start)).param("e", Timestamp.from(end)).param("p", paymentId)
                    .param("id", row.get("id")).update();
            notifications.notify(driverId, NotificationService.ACCOUNT_UPDATE, "Subscription active",
                    "You keep 100% of your ride money until " + DAY.format(end) + ". Thank you!", Map.of("kind", "PLAN"));
            audit.record(driverId, "SUBSCRIPTION_PAID", "SUBSCRIPTION", row.get("id"), (String) row.get("plan"));
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    // ------------------------------------------------------------------ earnings

    /** When a trip completes, record what the driver earned from each paid booking. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTripCompleted(TripCompletedEvent event) {
        try {
            recordEarnings(event.tripId());
        } catch (RuntimeException e) {
            log.error("Could not record earnings for trip {}: {}", event.tripId(), e.getMessage());
        }
    }

    void recordEarnings(UUID tripId) {
        tx.executeWithoutResult(st -> {
            Map<String, Object> trip = jdbc.sql("SELECT driver_id, status FROM trips WHERE id = :t")
                    .param("t", tripId).query().listOfRows().stream().findFirst().orElse(null);
            if (trip == null || !"COMPLETED".equals(trip.get("status"))) {
                return;
            }
            UUID driverId = (UUID) trip.get("driver_id");
            PlanDtos.PlanSettings s = settings();
            // Rides completed before this one decide whether this is still a free ride.
            long before = jdbc.sql("""
                            SELECT count(*) FROM trips t
                             WHERE t.driver_id = :d AND t.status = 'COMPLETED' AND t.id <> :t
                               AND EXISTS (SELECT 1 FROM bookings b WHERE b.trip_id = t.id AND b.status = 'COMPLETED')
                               AND t.departure_at <= (SELECT departure_at FROM trips WHERE id = :t)
                            """)
                    .param("d", driverId).param("t", tripId).query(Long.class).single();
            boolean subscribed = subscribedUntil(driverId, Instant.now()) != null;
            int allowance = s.freeRides() + bonusRides(driverId);
            String reason = before < allowance ? "FREE_RIDE" : subscribed ? "SUBSCRIBED" : "COMMISSION";
            BigDecimal pct = "COMMISSION".equals(reason) ? s.commissionPercent() : BigDecimal.ZERO;

            // What passengers paid for completed bookings (minus anything refunded), plus any offer discount:
            // the platform covers offers, so the driver earns on the full fare.
            List<Map<String, Object>> paid = jdbc.sql("""
                            SELECT b.id AS booking_id,
                                   sum(p.amount + p.discount_amount - coalesce(p.refund_amount, 0)) AS gross
                              FROM bookings b JOIN payments p ON p.booking_id = b.id
                             WHERE b.trip_id = :t AND b.status = 'COMPLETED'
                               AND p.status IN ('PAID', 'REFUND_PENDING', 'REFUNDED')
                             GROUP BY b.id
                            """)
                    .param("t", tripId).query().listOfRows();
            BigDecimal total = BigDecimal.ZERO;
            for (Map<String, Object> row : paid) {
                BigDecimal gross = (BigDecimal) row.get("gross");
                if (gross == null || gross.signum() <= 0) {
                    continue;
                }
                BigDecimal commission = gross.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                BigDecimal net = gross.subtract(commission);
                int inserted = jdbc.sql("""
                                INSERT INTO driver_earnings (id, booking_id, trip_id, driver_id, gross, commission_percent,
                                                             commission, net, reason)
                                VALUES (:id, :b, :t, :d, :g, :p, :c, :n, :r)
                                ON CONFLICT (booking_id) DO NOTHING
                                """)
                        .param("id", UUID.randomUUID()).param("b", row.get("booking_id")).param("t", tripId)
                        .param("d", driverId).param("g", gross).param("p", pct).param("c", commission).param("n", net)
                        .param("r", reason).update();
                if (inserted == 1) {
                    total = total.add(net);
                }
            }
            if (total.signum() > 0) {
                notifications.notify(driverId, NotificationService.ACCOUNT_UPDATE, "You earned ₹" + total.toPlainString(),
                        "COMMISSION".equals(reason)
                                ? "After " + s.commissionPercent().stripTrailingZeros().toPlainString()
                                  + "% commission. Subscribe to keep 100% of your ride money."
                                : "You keep 100% of this ride. It will be paid to your UPI in the weekly payout.",
                        Map.of("kind", "PLAN", "tripId", tripId.toString()));
            }
            nudge(driverId, before + 1, allowance, s, subscribed);
        });
    }

    /** Tells a driver when free rides are running out or used up (not when subscribed). */
    private void nudge(UUID driverId, long doneNow, int allowance, PlanDtos.PlanSettings s, boolean subscribed) {
        if (subscribed || allowance == 0) {
            return;
        }
        long left = allowance - doneNow;
        String pct = s.commissionPercent().stripTrailingZeros().toPlainString();
        if (left == 5) {
            notifications.notify(driverId, NotificationService.ACCOUNT_UPDATE, "5 free rides left",
                    "After " + allowance + " rides, a " + pct + "% commission applies unless you subscribe (₹"
                            + s.priceMonthly().stripTrailingZeros().toPlainString() + "/month).",
                    Map.of("kind", "PLAN"));
        } else if (left == 0) {
            notifications.notify(driverId, NotificationService.ACCOUNT_UPDATE, "Your free rides are used",
                    "From your next ride a " + pct + "% commission applies. Subscribe to keep 100% of your ride money.",
                    Map.of("kind", "PLAN"));
        }
    }

    /** Daily: remind drivers whose subscription ends within 3 days and who haven't renewed. */
    @Scheduled(cron = "0 0 10 * * *", zone = "Asia/Kolkata")
    public void remindExpiring() {
        tx.executeWithoutResult(st -> {
            List<Map<String, Object>> rows = jdbc.sql("""
                            SELECT s.id, s.driver_id, s.ends_at FROM driver_subscriptions s
                             WHERE s.status = 'ACTIVE' AND s.reminder_sent_at IS NULL
                               AND s.ends_at BETWEEN now() AND now() + INTERVAL '3 days'
                               AND NOT EXISTS (SELECT 1 FROM driver_subscriptions n
                                                WHERE n.driver_id = s.driver_id AND n.status = 'ACTIVE' AND n.ends_at > s.ends_at)
                            """).query().listOfRows();
            for (Map<String, Object> r : rows) {
                Instant end = ((Timestamp) r.get("ends_at")).toInstant();
                notifications.notify((UUID) r.get("driver_id"), NotificationService.ACCOUNT_UPDATE, "Subscription ends soon",
                        "Your plan ends on " + DAY.format(end) + ". Renew to keep 100% of your ride money.",
                        Map.of("kind", "PLAN"));
                jdbc.sql("UPDATE driver_subscriptions SET reminder_sent_at = now() WHERE id = :id").param("id", r.get("id")).update();
            }
        });
    }

    // ------------------------------------------------------------------ admin

    public PlanDtos.PlanOverview overview() {
        Map<String, Object> m = jdbc.sql("""
                        SELECT (SELECT count(DISTINCT driver_id) FROM driver_subscriptions
                                 WHERE status = 'ACTIVE' AND starts_at <= now() AND ends_at > now()) AS active_subs,
                               (SELECT coalesce(sum(amount), 0) FROM driver_subscriptions WHERE status = 'ACTIVE' AND plan <> 'GIFT') AS revenue,
                               (SELECT coalesce(sum(net), 0) FROM driver_earnings WHERE status = 'PENDING') AS due,
                               (SELECT coalesce(sum(commission), 0) FROM driver_earnings) AS commission
                        """).query().singleRow();
        return new PlanDtos.PlanOverview(settings(), ((Number) m.get("active_subs")).longValue(),
                (BigDecimal) m.get("revenue"), (BigDecimal) m.get("due"), (BigDecimal) m.get("commission"), payoutsDue());
    }

    public List<PlanDtos.PayoutDueRow> payoutsDue() {
        List<Map<String, Object>> rows = jdbc.sql("""
                        SELECT e.driver_id, sum(e.net) AS amount, count(*) AS bookings, min(e.created_at) AS oldest,
                               d.upi_id, d.account_name, u.phone
                          FROM driver_earnings e
                          JOIN users u ON u.id = e.driver_id
                          LEFT JOIN driver_payout_details d ON d.driver_id = e.driver_id
                         WHERE e.status = 'PENDING'
                         GROUP BY e.driver_id, d.upi_id, d.account_name, u.phone
                         ORDER BY min(e.created_at)
                        """).query().listOfRows();
        Map<UUID, CommonDtos.UserSummary> people = userMapper.summaries(rows.stream().map(r -> (UUID) r.get("driver_id")).toList());
        return rows.stream().map(r -> new PlanDtos.PayoutDueRow(people.get((UUID) r.get("driver_id")), (String) r.get("phone"),
                (String) r.get("upi_id"), (String) r.get("account_name"), (BigDecimal) r.get("amount"),
                ((Number) r.get("bookings")).intValue(), ((Timestamp) r.get("oldest")).toInstant())).toList();
    }

    /** The admin sent the driver everything pending (by UPI) and records it with the payment reference. */
    public PlanDtos.PayoutRow pay(UUID adminId, PlanDtos.PayoutRequest req) {
        PlanDtos.PayoutRow row = tx.execute(st -> {
            BigDecimal amount = jdbc.sql("SELECT coalesce(sum(net), 0) FROM driver_earnings WHERE driver_id = :d AND status = 'PENDING'")
                    .param("d", req.driverId()).query(BigDecimal.class).single();
            if (amount.signum() <= 0) {
                throw ApiException.conflict("NOTHING_DUE", "Nothing is due for this driver");
            }
            String upi = jdbc.sql("SELECT upi_id FROM driver_payout_details WHERE driver_id = :d")
                    .param("d", req.driverId()).query(String.class).optional().orElse(null);
            UUID id = UUID.randomUUID();
            jdbc.sql("""
                            INSERT INTO driver_payouts (id, driver_id, amount, upi_id, reference, note, paid_by)
                            VALUES (:id, :d, :a, :u, :r, :n, :by)
                            """)
                    .param("id", id).param("d", req.driverId()).param("a", amount).param("u", upi)
                    .param("r", req.reference().trim()).param("n", AuthService.blankToNull(req.note())).param("by", adminId)
                    .update();
            jdbc.sql("UPDATE driver_earnings SET status = 'PAID_OUT', payout_id = :p WHERE driver_id = :d AND status = 'PENDING'")
                    .param("p", id).param("d", req.driverId()).update();
            audit.record(adminId, "PAYOUT_RECORDED", "USER", req.driverId(), "₹" + amount.toPlainString() + " ref " + req.reference());
            notifications.notify(req.driverId(), NotificationService.ACCOUNT_UPDATE, "₹" + amount.toPlainString() + " paid to you",
                    "Your ride earnings were sent" + (upi == null ? "" : " to " + upi) + ". Reference: " + req.reference().trim(),
                    Map.of("kind", "PLAN"));
            return new PlanDtos.PayoutRow(id, userMapper.summary(req.driverId()), amount, upi, req.reference().trim(),
                    AuthService.blankToNull(req.note()), Instant.now());
        });
        return row;
    }

    public List<PlanDtos.PayoutRow> recentPayouts() {
        List<Map<String, Object>> rows = jdbc.sql("SELECT * FROM driver_payouts ORDER BY paid_at DESC LIMIT 100")
                .query().listOfRows();
        Map<UUID, CommonDtos.UserSummary> people = userMapper.summaries(rows.stream().map(r -> (UUID) r.get("driver_id")).toList());
        return rows.stream().map(r -> new PlanDtos.PayoutRow((UUID) r.get("id"), people.get((UUID) r.get("driver_id")),
                (BigDecimal) r.get("amount"), (String) r.get("upi_id"), (String) r.get("reference"), (String) r.get("note"),
                ((Timestamp) r.get("paid_at")).toInstant())).toList();
    }

    public List<PlanDtos.SubscriptionRow> subscriptions() {
        List<Map<String, Object>> rows = jdbc.sql("""
                        SELECT s.*, u.phone FROM driver_subscriptions s JOIN users u ON u.id = s.driver_id
                         WHERE s.status = 'ACTIVE' ORDER BY s.ends_at DESC LIMIT 200
                        """).query().listOfRows();
        Map<UUID, CommonDtos.UserSummary> people = userMapper.summaries(rows.stream().map(r -> (UUID) r.get("driver_id")).toList());
        return rows.stream().map(r -> new PlanDtos.SubscriptionRow((UUID) r.get("id"), people.get((UUID) r.get("driver_id")),
                (String) r.get("phone"), (String) r.get("plan"), (BigDecimal) r.get("amount"), (String) r.get("status"),
                ts(r.get("starts_at")), ts(r.get("ends_at")), (String) r.get("note"), ts(r.get("created_at")))).toList();
    }

    /** Free subscription days from the admin (promotions, testing). */
    public void gift(UUID adminId, UUID driverId, PlanDtos.GiftRequest req) {
        users.findById(driverId).orElseThrow(() -> ApiException.notFound("User"));
        tx.executeWithoutResult(st -> {
            Instant start = latestEnd(driverId);
            if (start == null || start.isBefore(Instant.now())) {
                start = Instant.now();
            }
            Instant end = start.plus(Duration.ofDays(req.days()));
            UUID id = UUID.randomUUID();
            jdbc.sql("""
                            INSERT INTO driver_subscriptions (id, driver_id, plan, amount, status, starts_at, ends_at, granted_by, note)
                            VALUES (:id, :d, 'GIFT', 0, 'ACTIVE', :s, :e, :by, :n)
                            """)
                    .param("id", id).param("d", driverId).param("s", Timestamp.from(start)).param("e", Timestamp.from(end))
                    .param("by", adminId).param("n", AuthService.blankToNull(req.note())).update();
            audit.record(adminId, "SUBSCRIPTION_GIFTED", "USER", driverId, req.days() + " days");
            notifications.notify(driverId, NotificationService.ACCOUNT_UPDATE, "Free subscription",
                    "You received " + req.days() + " days of subscription: keep 100% of your ride money until "
                            + DAY.format(end) + ".", Map.of("kind", "PLAN"));
        });
    }

    private static Instant ts(Object o) {
        return o == null ? null : ((Timestamp) o).toInstant();
    }

    private static String shortName(String address) {
        return address == null ? "" : address.split(",")[0].trim();
    }
}
