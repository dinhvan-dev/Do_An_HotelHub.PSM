package com.hotelhub.assistant.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name="assistant_messages", indexes=@Index(name="idx_assistant_message_conversation",columnList="conversation_id,id"))
public class ChatMessage {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="conversation_id",nullable=false)
    private ChatConversation conversation;

    @Enumerated(EnumType.STRING) @Column(nullable=false,length=16)
    private MessageRole role;

    @Column(nullable=false,columnDefinition="text")
    private String content;

    @Column(name="room_context",columnDefinition="text")
    private String roomContext;

    @Column(name="created_at",nullable=false,updatable=false)
    private Instant createdAt;


    protected ChatMessage() {}
    public ChatMessage(ChatConversation conversation, MessageRole role, String content) {
        this.conversation=conversation;
        this.role=role;
        this.content=content;
        this.createdAt=Instant.now();
    }
    public void setRoomContext(String roomContext) {
        this.roomContext=roomContext;
    }

    public String getRoomContext() {
        return roomContext;
    }

    public Long getId() {
        return id;
    }

    public MessageRole getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
