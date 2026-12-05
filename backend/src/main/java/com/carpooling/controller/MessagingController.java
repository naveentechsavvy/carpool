package com.carpooling.controller;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.MessagingDtos;
import com.carpooling.exception.ApiException;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.ChatService;
import com.carpooling.service.NotificationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Chat (REST + STOMP) and notifications. */
@Controller
@ResponseBody
@Tag(name = "Chat & notifications")
public class MessagingController {

    private final ChatService chat;
    private final NotificationService notifications;

    public MessagingController(ChatService chat, NotificationService notifications) {
        this.chat = chat;
        this.notifications = notifications;
    }

    // ---- chat over REST

    @GetMapping("/api/v1/chats")
    public List<MessagingDtos.ConversationResponse> conversations(@CurrentUserId UUID me) {
        return chat.conversations(me);
    }

    @GetMapping("/api/v1/bookings/{bookingId}/messages")
    public List<MessagingDtos.ChatMessageResponse> history(@CurrentUserId UUID me, @PathVariable UUID bookingId,
                                                           @RequestParam(required = false)
                                                           @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before,
                                                           @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return chat.history(me, bookingId, before, size);
    }

    @PostMapping("/api/v1/bookings/{bookingId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public MessagingDtos.ChatMessageResponse send(@CurrentUserId UUID me, @PathVariable UUID bookingId,
                                                  @Valid @RequestBody MessagingDtos.SendMessageRequest req) {
        return chat.send(me, bookingId, req.body());
    }

    @PostMapping("/api/v1/bookings/{bookingId}/messages/read")
    public Map<String, Integer> markRead(@CurrentUserId UUID me, @PathVariable UUID bookingId) {
        return Map.of("updated", chat.markRead(me, bookingId));
    }

    // ---- chat over STOMP: SEND /app/chat/{bookingId} with {"body": "..."}

    @MessageMapping("/chat/{bookingId}")
    public void stompSend(@DestinationVariable UUID bookingId, @Payload MessagingDtos.SendMessageRequest req,
                          Principal principal) {
        chat.send(UUID.fromString(principal.getName()), bookingId, req.body());
    }

    @MessageExceptionHandler(ApiException.class)
    @SendToUser(value = "/queue/errors", broadcast = false)
    public Map<String, String> stompError(ApiException e) {
        return Map.of("code", e.getCode(), "message", e.getMessage());
    }

    // ---- notifications

    @GetMapping("/api/v1/notifications")
    public CommonDtos.PageResponse<MessagingDtos.NotificationResponse> list(@CurrentUserId UUID me,
                                                                           @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                           @RequestParam(defaultValue = "30") @Min(1) @Max(100) int size) {
        return notifications.list(me, page, size);
    }

    @GetMapping("/api/v1/notifications/unread-count")
    public MessagingDtos.UnreadCountResponse unread(@CurrentUserId UUID me) {
        return new MessagingDtos.UnreadCountResponse(notifications.unreadCount(me));
    }

    @PostMapping("/api/v1/notifications/{id}/read")
    public CommonDtos.MessageResponse read(@CurrentUserId UUID me, @PathVariable UUID id) {
        notifications.markRead(me, id);
        return new CommonDtos.MessageResponse("ok");
    }

    @PostMapping("/api/v1/notifications/read-all")
    public Map<String, Integer> readAll(@CurrentUserId UUID me) {
        return Map.of("updated", notifications.markAllRead(me));
    }

    @PostMapping("/api/v1/devices")
    public CommonDtos.MessageResponse registerDevice(@CurrentUserId UUID me,
                                                     @Valid @RequestBody MessagingDtos.DeviceTokenRequest req) {
        notifications.registerDevice(me, req.token(), req.platform());
        return new CommonDtos.MessageResponse("Device registered");
    }

    @DeleteMapping("/api/v1/devices")
    public CommonDtos.MessageResponse unregisterDevice(@CurrentUserId UUID me,
                                                       @Valid @RequestBody MessagingDtos.DeviceTokenRequest req) {
        notifications.unregisterDevice(me, req.token());
        return new CommonDtos.MessageResponse("Device removed");
    }
}
