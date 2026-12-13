package com.hotelhub.assistant.repository;

import com.hotelhub.assistant.domain.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ChatMessageRepository extends JpaRepository<ChatMessage,Long> {

    List<ChatMessage> findByConversation_IdAndConversation_OwnerIdOrderByIdDesc(
            String conversationId, String ownerId, Pageable pageable);

    Optional<ChatMessage> findFirstByConversation_IdAndConversation_OwnerIdOrderByIdDesc(String conversationId, String ownerId);

    @Modifying
    @Query("delete from ChatMessage m where m.conversation.id = :conversationId")
    void deleteByConversationId(@Param("conversationId") String conversationId);
}
