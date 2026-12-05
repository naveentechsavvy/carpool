package com.carpooling.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/** Chat, notifications and device registration. */
public final class MessagingDtos {

    private MessagingDtos() {
    }

    public record SendMessageRequest(@NotBlank @Size(max = 2000) String body) {
    }

    public record ChatMessageResponse(UUID id, UUID bookingId, UUID senderId, String body, Instant createdAt,
                                      Instant readAt) {
    }

    /** One chat thread (= one booking) in the chat list. */
    public record ConversationResponse(UUID bookingId, UUID tripId, String tripTitle, Instant departureAt,
                                       CommonDtos.UserSummary otherUser, String myRole, String bookingStatus,
                                       String lastMessage, Instant lastMessageAt, long unreadCount) {
    }

    public record NotificationResponse(UUID id, String type, String title, String body, String data,
                                       boolean read, Instant createdAt) {
    }

    public record UnreadCountResponse(long unread) {
    }

    public record DeviceTokenRequest(@NotBlank @Size(max = 512) String token,
                                     @NotBlank @Pattern(regexp = "ANDROID|IOS|WEB") String platform) {
    }
}
