package com.carpooling.service;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.ReferralDtos;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Refer friends. A friend who signs up with your code (or enters it before their first ride) and then
 * completes a first ride, as driver or passenger, earns both of you extra free rides: rides with no
 * commission when driving. The number is the admin setting {@code driver.referral_bonus_rides}.
 */
@Service
public class ReferralService {

    private static final Logger log = LoggerFactory.getLogger(ReferralService.class);
    /** No 0/O or 1/I, so codes are easy to read out and type. */
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final DriverPlanService plans;
    private final NotificationService notifications;
    private final UserMapper userMapper;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public ReferralService(JdbcClient jdbc, DriverPlanService plans, NotificationService notifications,
                           UserMapper userMapper, AuditService audit, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.plans = plans;
        this.notifications = notifications;
        this.userMapper = userMapper;
        this.audit = audit;
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // ------------------------------------------------------------------ codes

    /** The user's share code, created on first use. */
    public String codeFor(UUID userId) {
        String existing = jdbc.sql("SELECT code FROM referral_codes WHERE user_id = :u").param("u", userId)
                .query(String.class).optional().orElse(null);
        if (existing != null) {
            return existing;
        }
        for (int attempt = 0; attempt < 10; attempt++) {
            String code = randomCode();
            int inserted = jdbc.sql("""
                            INSERT INTO referral_codes (user_id, code) VALUES (:u, :c)
                            ON CONFLICT DO NOTHING
                            """)
                    .param("u", userId).param("c", code).update();
            if (inserted == 1) {
                return code;
            }
            // Either the code was taken (try another) or another request just created this user's code.
            String now = jdbc.sql("SELECT code FROM referral_codes WHERE user_id = :u").param("u", userId)
                    .query(String.class).optional().orElse(null);
            if (now != null) {
                return now;
            }
        }
        throw new IllegalStateException("Could not create a referral code");
    }

    private static String randomCode() {
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    static String normalize(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    // ------------------------------------------------------------------ linking a friend

    /** The owner of a code, or a clear error when no one has it. */
    public UUID checkCode(String code) {
        return jdbc.sql("SELECT user_id FROM referral_codes WHERE code = :c").param("c", normalize(code))
                .query(UUID.class).optional()
                .orElseThrow(() -> ApiException.badRequest("INVALID_REFERRAL_CODE", "This referral code is not valid"));
    }

    /**
     * Records that {@code newUserId} was invited by the owner of {@code code}. Called during sign-up (inside
     * its transaction) or later from "Enter a friend's code". Throws when the code is unknown or not allowed.
     */
    public void attach(UUID newUserId, String code) {
        UUID referrer = checkCode(code);
        if (referrer.equals(newUserId)) {
            throw ApiException.badRequest("OWN_REFERRAL_CODE", "You can't use your own code");
        }
        // No swapping codes: if this person already invited the code's owner, it can't go the other way too.
        boolean reverse = jdbc.sql("SELECT count(*) FROM referrals WHERE referrer_id = :me AND referred_id = :r")
                .param("me", newUserId).param("r", referrer).query(Long.class).single() > 0;
        if (reverse) {
            throw ApiException.badRequest("REFERRAL_NOT_ALLOWED", "You invited this person, so you can't use their code");
        }
        int inserted = jdbc.sql("""
                        INSERT INTO referrals (id, referrer_id, referred_id) VALUES (:id, :r, :u)
                        ON CONFLICT (referred_id) DO NOTHING
                        """)
                .param("id", UUID.randomUUID()).param("r", referrer).param("u", newUserId).update();
        if (inserted == 0) {
            throw ApiException.conflict("ALREADY_REFERRED", "A referral code is already linked to your account");
        }
        notifications.notify(referrer, NotificationService.ACCOUNT_UPDATE, "A friend joined with your code",
                "When they complete their first ride, you both get " + plans.settings().referralBonusRides()
                        + " extra free rides.", Map.of("kind", "REFERRAL"));
    }

    /** "Enter a friend's code" after sign-up: allowed until the first completed ride. */
    public ReferralDtos.ReferralSummary apply(UUID userId, String code) {
        if (!canApplyCode(userId)) {
            throw ApiException.conflict("REFERRAL_CLOSED",
                    "A friend's code can be added only before your first completed ride");
        }
        tx.executeWithoutResult(st -> attach(userId, code));
        audit.record(userId, "REFERRAL_CODE_APPLIED", "USER", userId, normalize(code));
        return summary(userId);
    }

    private boolean canApplyCode(UUID userId) {
        boolean referred = jdbc.sql("SELECT count(*) FROM referrals WHERE referred_id = :u").param("u", userId)
                .query(Long.class).single() > 0;
        return !referred && completedRides(userId) == 0;
    }

    /** Completed rides as passenger plus completed trips (with passengers) as driver. */
    private long completedRides(UUID userId) {
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM bookings WHERE passenger_id = :u AND status = 'COMPLETED')
                             + (SELECT count(*) FROM trips t WHERE t.driver_id = :u AND t.status = 'COMPLETED'
                                   AND EXISTS (SELECT 1 FROM bookings b WHERE b.trip_id = t.id AND b.status = 'COMPLETED'))
                        """)
                .param("u", userId).query(Long.class).single();
    }

    // ------------------------------------------------------------------ reward

    /** A completed trip may be the first ride of a referred driver or passenger: reward both sides. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTripCompleted(DriverPlanService.TripCompletedEvent event) {
        try {
            List<UUID> riders = jdbc.sql("""
                            SELECT passenger_id FROM bookings WHERE trip_id = :t AND status = 'COMPLETED'
                            UNION
                            SELECT t.driver_id FROM trips t WHERE t.id = :t AND t.status = 'COMPLETED'
                               AND EXISTS (SELECT 1 FROM bookings b WHERE b.trip_id = t.id AND b.status = 'COMPLETED')
                            """)
                    .param("t", event.tripId()).query(UUID.class).list();
            for (UUID u : riders) {
                reward(u);
            }
        } catch (RuntimeException e) {
            log.error("Could not process referral rewards for trip {}: {}", event.tripId(), e.getMessage());
        }
    }

    void reward(UUID referredId) {
        tx.executeWithoutResult(st -> {
            int bonus = plans.settings().referralBonusRides();
            UUID referrer = jdbc.sql("""
                            UPDATE referrals SET status = 'REWARDED', rewarded_at = now(),
                                   referrer_rides = :n, referred_rides = :n
                             WHERE referred_id = :u AND status = 'PENDING'
                            RETURNING referrer_id
                            """)
                    .param("n", bonus).param("u", referredId).query(UUID.class).optional().orElse(null);
            if (referrer == null || bonus == 0) {
                return;
            }
            String friend = userMapper.summary(referredId).fullName();
            String inviter = userMapper.summary(referrer).fullName();
            notifications.notify(referrer, NotificationService.ACCOUNT_UPDATE, "You earned " + bonus + " free rides",
                    friend + " completed their first ride. When you drive, " + bonus
                            + " more rides have no commission.", Map.of("kind", "REFERRAL"));
            notifications.notify(referredId, NotificationService.ACCOUNT_UPDATE, "You earned " + bonus + " free rides",
                    "Thanks for joining through " + inviter + ". When you drive, " + bonus
                            + " more rides have no commission.", Map.of("kind", "REFERRAL"));
        });
    }

    // ------------------------------------------------------------------ summary

    public ReferralDtos.ReferralSummary summary(UUID userId) {
        String code = codeFor(userId);
        int perFriend = plans.settings().referralBonusRides();
        List<Map<String, Object>> rows = jdbc.sql("""
                        SELECT referred_id, status, referrer_rides, created_at FROM referrals
                         WHERE referrer_id = :u ORDER BY created_at DESC LIMIT 200
                        """)
                .param("u", userId).query().listOfRows();
        Map<UUID, CommonDtos.UserSummary> people = userMapper.summaries(
                rows.stream().map(r -> (UUID) r.get("referred_id")).toList());
        List<ReferralDtos.ReferralFriend> friends = rows.stream().map(r -> new ReferralDtos.ReferralFriend(
                people.get((UUID) r.get("referred_id")), (String) r.get("status"),
                ((Number) r.get("referrer_rides")).intValue(), ((Timestamp) r.get("created_at")).toInstant())).toList();
        int rewarded = (int) friends.stream().filter(f -> "REWARDED".equals(f.status())).count();

        Map<String, Object> mine = jdbc.sql("SELECT referrer_id, status FROM referrals WHERE referred_id = :u")
                .param("u", userId).query().listOfRows().stream().findFirst().orElse(null);
        CommonDtos.UserSummary referredBy = mine == null ? null : userMapper.summary((UUID) mine.get("referrer_id"));
        return new ReferralDtos.ReferralSummary(code, perFriend, friends.size(), rewarded, plans.bonusRides(userId),
                referredBy, mine == null ? null : (String) mine.get("status"), canApplyCode(userId), friends);
    }
}
