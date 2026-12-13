package com.hotelhub.assistant.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "assistant_conversations",
        indexes = @Index(name="idx_assistant_owner_updated",
                columnList="owner_id,updated_at"))
public class ChatConversation {
    @Id
    @Column(length=36) private String id;
    @Column(name="owner_id", nullable=false, length=128) private String ownerId;
    @Column(nullable=false, length=120) private String title;
    @Column(name="created_at", nullable=false, updatable=false) private Instant createdAt;
    @Column(name="updated_at", nullable=false) private Instant updatedAt;
    protected ChatConversation() {}

    public ChatConversation(String ownerId, String title) {
        this.id= UUID.randomUUID().toString(); this.ownerId=ownerId; this.title=title;
        this.createdAt=Instant.now(); this.updatedAt=createdAt;
    }

    public void touch() {
        updatedAt=Instant.now();
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getTitle() {
        return title;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
