package com.carpooling.service;

import com.carpooling.integration.FcmClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.HashMap;
import java.util.Map;

/**
 * Delivers notifications after the database transaction commits: over WebSocket to any open app
 * session ({@code /user/queue/notifications}) and through FCM to the user's devices.
 */
@Component
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final SimpMessagingTemplate ws;
    private final FcmClient fcm;
    private final NotificationService notifications;

    public NotificationDispatcher(SimpMessagingTemplate ws, FcmClient fcm, NotificationService notifications) {
        this.ws = ws;
        this.fcm = fcm;
        this.notifications = notifications;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNotification(NotificationService.NotificationEvent event) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("id", event.notificationId() == null ? null : event.notificationId().toString());
            payload.put("type", event.type());
            payload.put("title", event.title());
            payload.put("body", event.body());
            payload.put("data", event.data());
            ws.convertAndSendToUser(event.userId().toString(), "/queue/notifications", payload);
        } catch (RuntimeException e) {
            log.debug("WebSocket delivery failed: {}", e.getMessage());
        }

        if (!fcm.isEnabled()) {
            return;
        }
        Map<String, String> data = new HashMap<>(event.data());
        data.put("type", event.type());
        if (event.notificationId() != null) {
            data.put("notificationId", event.notificationId().toString());
        }
        for (String token : notifications.deviceTokens(event.userId())) {
            FcmClient.SendResult result = fcm.send(token, event.title(), event.body(), data);
            if (result == FcmClient.SendResult.INVALID_TOKEN) {
                notifications.removeInvalidToken(token);
            }
        }
    }
}
