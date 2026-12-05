package com.carpooling.service;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.MessagingDtos;
import com.carpooling.entity.DeviceToken;
import com.carpooling.entity.Notification;
import com.carpooling.exception.ApiException;
import com.carpooling.repository.DeviceTokenRepository;
import com.carpooling.repository.NotificationRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * In-app notification history plus real-time delivery. {@link #notify} saves the notification in
 * the caller's transaction; WebSocket and FCM delivery happen only AFTER that transaction commits
 * (see {@link NotificationDispatcher}), so a rolled-back action never sends a notification.
 */
@Service
public class NotificationService {

    /** Notification types; the app uses them to choose an icon and the screen to open. */
    public static final String BOOKING_REQUESTED = "BOOKING_REQUESTED";
    public static final String BOOKING_ACCEPTED = "BOOKING_ACCEPTED";
    public static final String BOOKING_REJECTED = "BOOKING_REJECTED";
    public static final String BOOKING_CANCELLED = "BOOKING_CANCELLED";
    public static final String BOOKING_EXPIRED = "BOOKING_EXPIRED";
    public static final String TRIP_CANCELLED = "TRIP_CANCELLED";
    public static final String TRIP_UPDATED = "TRIP_UPDATED";
    public static final String TRIP_REMINDER = "TRIP_REMINDER";
    public static final String TRIP_STARTED = "TRIP_STARTED";
    public static final String TRIP_COMPLETED = "TRIP_COMPLETED";
    public static final String PAYMENT_RECEIVED = "PAYMENT_RECEIVED";
    public static final String PAYMENT_REFUNDED = "PAYMENT_REFUNDED";
    public static final String CHAT_MESSAGE = "CHAT_MESSAGE";
    public static final String VERIFICATION_UPDATE = "VERIFICATION_UPDATE";
    public static final String ACCOUNT_UPDATE = "ACCOUNT_UPDATE";
    public static final String SOS_ALERT = "SOS_ALERT";
    public static final String RIDE_INVITE = "RIDE_INVITE";
    public static final String RIDE_MATCH = "RIDE_MATCH";
    public static final String INVITE_ACCEPTED = "INVITE_ACCEPTED";
    public static final String INVITE_DECLINED = "INVITE_DECLINED";
    public static final String AUTO_REQUESTED = "AUTO_REQUESTED";

    /** Published inside the transaction; handled after commit. {@code notificationId} is null for push-only. */
    public record NotificationEvent(UUID notificationId, UUID userId, String type, String title, String body,
                                    Map<String, String> data) {
    }

    private final NotificationRepository repo;
    private final DeviceTokenRepository devices;
    private final ApplicationEventPublisher events;
    private final JsonMapper json;

    public NotificationService(NotificationRepository repo, DeviceTokenRepository devices,
                               ApplicationEventPublisher events, JsonMapper json) {
        this.repo = repo;
        this.devices = devices;
        this.events = events;
        this.json = json;
    }

    @Transactional
    public void notify(UUID userId, String type, String title, String body, Map<String, String> data) {
        Map<String, String> payload = data == null ? Map.of() : data;
        Notification n = repo.save(new Notification(userId, type, truncate(title, 150), truncate(body, 500),
                payload.isEmpty() ? null : json.writeValueAsString(payload)));
        events.publishEvent(new NotificationEvent(n.getId(), userId, type, n.getTitle(), n.getBody(), payload));
    }

    /** Real-time push without storing it in the history (used for chat messages). */
    public void pushOnly(UUID userId, String type, String title, String body, Map<String, String> data) {
        events.publishEvent(new NotificationEvent(null, userId, type, truncate(title, 150), truncate(body, 500),
                data == null ? Map.of() : data));
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<MessagingDtos.NotificationResponse> list(UUID userId, int page, int size) {
        return CommonDtos.PageResponse.of(repo.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size)),
                NotificationService::toResponse);
    }

    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return repo.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public void markRead(UUID userId, UUID notificationId) {
        if (!repo.existsById(notificationId)) {
            throw ApiException.notFound("Notification");
        }
        repo.markRead(notificationId, userId, Instant.now());
    }

    @Transactional
    public int markAllRead(UUID userId) {
        return repo.markAllRead(userId, Instant.now());
    }

    /** Registers (or moves) an FCM token to this user. A token belongs to one install, hence one user. */
    @Transactional
    public void registerDevice(UUID userId, String token, String platform) {
        DeviceToken existing = devices.findByToken(token).orElse(null);
        if (existing == null) {
            devices.save(new DeviceToken(userId, token, platform));
        } else {
            existing.setUserId(userId);
            existing.setPlatform(platform);
        }
    }

    @Transactional
    public void unregisterDevice(UUID userId, String token) {
        devices.deleteByTokenAndUserId(token, userId);
    }

    @Transactional(readOnly = true)
    public List<String> deviceTokens(UUID userId) {
        return devices.findByUserId(userId).stream().map(DeviceToken::getToken).toList();
    }

    @Transactional
    public void removeInvalidToken(String token) {
        devices.deleteByToken(token);
    }

    @Transactional
    public void removeAllDevices(UUID userId) {
        devices.deleteAllForUser(userId);
    }

    public static MessagingDtos.NotificationResponse toResponse(Notification n) {
        return new MessagingDtos.NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getData(),
                n.getReadAt() != null, n.getCreatedAt());
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
