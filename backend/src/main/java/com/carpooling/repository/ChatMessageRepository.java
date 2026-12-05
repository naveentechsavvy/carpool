package com.carpooling.repository;

import com.carpooling.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    @Query("""
            select m from ChatMessage m where m.bookingId = :bookingId and m.createdAt < :before
            order by m.createdAt desc
            """)
    List<ChatMessage> findPage(@Param("bookingId") UUID bookingId, @Param("before") Instant before, Pageable pageable);

    @Modifying
    @Query("""
            update ChatMessage m set m.readAt = :now
             where m.bookingId = :bookingId and m.senderId <> :readerId and m.readAt is null
            """)
    int markRead(@Param("bookingId") UUID bookingId, @Param("readerId") UUID readerId, @Param("now") Instant now);
}
