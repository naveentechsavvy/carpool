package com.carpooling.service;

import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.MessagingDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.ChatMessage;
import com.carpooling.entity.Trip;
import com.carpooling.exception.ApiException;
import com.carpooling.mapper.TripMapper;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.ChatMessageRepository;
import com.carpooling.repository.ChatQueryRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserBlockRepository;
import com.carpooling.repository.UserProfileRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Passenger-driver chat. A conversation is a booking, so only the trip's driver and that booking's
 * passenger can read or write it. Messages are stored first; real-time delivery over WebSocket
 * ({@code /user/queue/chat}) happens after the transaction commits.
 */
@Service
public class ChatService {

    public record ChatEvent(MessagingDtos.ChatMessageResponse message, UUID passengerId, UUID driverId,
                            UUID recipientId, String senderName) {
    }

    private final ChatMessageRepository messages;
    private final ChatQueryRepository queries;
    private final BookingRepository bookings;
    private final TripRepository trips;
    private final UserBlockRepository blocks;
    private final UserProfileRepository profiles;
    private final UserMapper users;
    private final NotificationService notifications;
    private final ApplicationEventPublisher events;
    private final SimpMessagingTemplate ws;

    public ChatService(ChatMessageRepository messages, ChatQueryRepository queries, BookingRepository bookings,
                       TripRepository trips, UserBlockRepository blocks, UserProfileRepository profiles, UserMapper users,
                       NotificationService notifications, ApplicationEventPublisher events, SimpMessagingTemplate ws) {
        this.messages = messages;
        this.queries = queries;
        this.bookings = bookings;
        this.trips = trips;
        this.blocks = blocks;
        this.profiles = profiles;
        this.users = users;
        this.notifications = notifications;
        this.events = events;
        this.ws = ws;
    }

    private record Thread(Booking booking, Trip trip) {
        UUID otherParty(UUID me) {
            return me.equals(booking.getPassengerId()) ? trip.getDriverId() : booking.getPassengerId();
        }
    }

    @Transactional
    public MessagingDtos.ChatMessageResponse send(UUID senderId, UUID bookingId, String body) {
        Thread t = authorise(senderId, bookingId);
        if (!t.booking().getStatus().isActive()) {
            throw ApiException.conflict("CHAT_CLOSED", "Chat is only open for pending and confirmed bookings");
        }
        UUID recipient = t.otherParty(senderId);
        if (blocks.blockedEitherWay(senderId, recipient)) {
            throw ApiException.forbidden("You can't message this user");
        }
        String text = body == null ? "" : body.strip();
        if (text.isEmpty() || text.length() > 2000) {
            throw ApiException.badRequest("INVALID_MESSAGE", "Message must be 1-2000 characters");
        }
        ChatMessage m = messages.saveAndFlush(new ChatMessage(bookingId, senderId, text));
        MessagingDtos.ChatMessageResponse dto = toResponse(m);
        String senderName = profiles.findById(senderId).map(p -> p.getFullName()).orElse("New message");
        events.publishEvent(new ChatEvent(dto, t.booking().getPassengerId(), t.trip().getDriverId(), recipient, senderName));
        return dto;
    }

    /** Runs on another thread after commit, so the push notification it triggers is not tied to the finished transaction. */
    @org.springframework.scheduling.annotation.Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deliver(ChatEvent e) {
        ws.convertAndSendToUser(e.passengerId().toString(), "/queue/chat", e.message());
        ws.convertAndSendToUser(e.driverId().toString(), "/queue/chat", e.message());
        String preview = e.message().body().length() > 100 ? e.message().body().substring(0, 100) + "…" : e.message().body();
        notifications.pushOnly(e.recipientId(), NotificationService.CHAT_MESSAGE, e.senderName(), preview,
                Map.of("bookingId", e.message().bookingId().toString()));
    }

    /** Messages newest first; pass {@code before} (the oldest createdAt you have) to page back. */
    @Transactional(readOnly = true)
    public List<MessagingDtos.ChatMessageResponse> history(UUID userId, UUID bookingId, Instant before, int size) {
        authorise(userId, bookingId);
        return messages.findPage(bookingId, before == null ? Instant.now().plusSeconds(60) : before,
                        PageRequest.of(0, Math.min(Math.max(size, 1), 100)))
                .stream().map(ChatService::toResponse).toList();
    }

    @Transactional
    public int markRead(UUID userId, UUID bookingId) {
        authorise(userId, bookingId);
        return messages.markRead(bookingId, userId, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<MessagingDtos.ConversationResponse> conversations(UUID userId) {
        List<ChatQueryRepository.ConversationRow> rows = queries.conversations(userId);
        List<UUID> others = rows.stream().map(r -> userId.equals(r.passengerId()) ? r.driverId() : r.passengerId()).toList();
        Map<UUID, CommonDtos.UserSummary> summaries = users.summaries(others);
        List<MessagingDtos.ConversationResponse> result = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            ChatQueryRepository.ConversationRow r = rows.get(i);
            boolean iAmDriver = userId.equals(r.driverId());
            result.add(new MessagingDtos.ConversationResponse(r.bookingId(), r.tripId(),
                    TripMapper.shortPlace(r.originAddress()) + " → " + TripMapper.shortPlace(r.destinationAddress()),
                    r.departureAt(), summaries.get(others.get(i)), iAmDriver ? "DRIVER" : "PASSENGER", r.bookingStatus(),
                    r.lastBody(), r.lastAt(), r.unread()));
        }
        return result;
    }

    /** Throws unless the user is the booking's passenger or the trip's driver. */
    public boolean isParticipant(UUID userId, UUID bookingId) {
        try {
            authorise(userId, bookingId);
            return true;
        } catch (ApiException e) {
            return false;
        }
    }

    private Thread authorise(UUID userId, UUID bookingId) {
        Booking b = bookings.findById(bookingId).orElseThrow(() -> ApiException.notFound("Conversation"));
        Trip trip = trips.findById(b.getTripId()).orElseThrow(() -> ApiException.notFound("Conversation"));
        if (!userId.equals(b.getPassengerId()) && !userId.equals(trip.getDriverId())) {
            throw ApiException.notFound("Conversation");
        }
        return new Thread(b, trip);
    }

    static MessagingDtos.ChatMessageResponse toResponse(ChatMessage m) {
        return new MessagingDtos.ChatMessageResponse(m.getId(), m.getBookingId(), m.getSenderId(), m.getBody(),
                m.getCreatedAt(), m.getReadAt());
    }
}
