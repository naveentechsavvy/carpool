package com.carpooling.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_blocks")
public class UserBlock {

    @Embeddable
    public record Key(@Column(name = "blocker_id") UUID blockerId,
                      @Column(name = "blocked_id") UUID blockedId) implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected UserBlock() {
    }

    public UserBlock(UUID blockerId, UUID blockedId) {
        this.id = new Key(blockerId, blockedId);
    }

    public Key getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
}
