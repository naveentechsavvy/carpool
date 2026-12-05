package com.carpooling.config;

import com.carpooling.entity.User;
import com.carpooling.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.security.Principal;
import java.util.UUID;

/**
 * STOMP over WebSocket at {@code /ws}.
 * <ul>
 *   <li>CONNECT must carry {@code Authorization: Bearer <access token>}; otherwise it is refused.</li>
 *   <li>Clients may only SUBSCRIBE to their own {@code /user/queue/...} destinations (chat, notifications).</li>
 *   <li>Clients may SEND only to {@code /app/chat/{bookingId}}; the chat controller checks that the sender
 *       is a participant of that booking.</li>
 * </ul>
 * The in-memory broker suits one backend instance; several instances would need a broker relay.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebSocketConfig.class);

    private final JwtDecoder jwtDecoder;
    private final UserRepository users;
    private final AppProperties props;

    public WebSocketConfig(JwtDecoder jwtDecoder, UserRepository users, AppProperties props) {
        this.jwtDecoder = jwtDecoder;
        this.users = users;
        this.props = props;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Browsers are limited to the configured origins; native mobile apps send no Origin header.
        registry.addEndpoint("/ws").setAllowedOrigins(props.cors().allowedOrigins().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        ThreadPoolTaskScheduler heartbeat = new ThreadPoolTaskScheduler();
        heartbeat.setPoolSize(1);
        heartbeat.setThreadNamePrefix("ws-heartbeat-");
        heartbeat.initialize();
        registry.enableSimpleBroker("/queue").setHeartbeatValue(new long[]{10_000, 10_000}).setTaskScheduler(heartbeat);
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null || accessor.getCommand() == null) {
                    return message;
                }
                switch (accessor.getCommand()) {
                    case CONNECT -> accessor.setUser(authenticate(accessor));
                    case SUBSCRIBE -> {
                        String destination = accessor.getDestination();
                        if (accessor.getUser() == null || destination == null || !destination.startsWith("/user/queue/")) {
                            throw new MessageDeliveryException("Subscribing to this destination is not allowed");
                        }
                    }
                    case SEND -> {
                        String destination = accessor.getDestination();
                        if (accessor.getUser() == null || destination == null || !destination.startsWith("/app/chat/")) {
                            throw new MessageDeliveryException("Sending to this destination is not allowed");
                        }
                    }
                    default -> {
                        // DISCONNECT, UNSUBSCRIBE, ACK... need no checks.
                    }
                }
                return message;
            }
        });
    }

    private Principal authenticate(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new MessageDeliveryException("Missing access token");
        }
        try {
            String userId = jwtDecoder.decode(header.substring(7)).getSubject();
            User.Status status = users.findById(UUID.fromString(userId)).map(User::getStatus).orElse(null);
            if (status != User.Status.ACTIVE) {
                throw new MessageDeliveryException("This account can't connect");
            }
            return () -> userId;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("WebSocket CONNECT with an invalid token: {}", e.getMessage());
            throw new MessageDeliveryException("Invalid access token");
        }
    }
}
