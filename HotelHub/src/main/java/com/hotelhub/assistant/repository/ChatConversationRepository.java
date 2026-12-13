package com.hotelhub.assistant.repository;

import com.hotelhub.assistant.domain.ChatConversation;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface ChatConversationRepository extends JpaRepository<ChatConversation,String> {

    Optional<ChatConversation> findByIdAndOwnerId(String id, String ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ChatConversation> findOneByIdAndOwnerId(String id, String ownerId);

    List<ChatConversation> findByOwnerIdOrderByUpdatedAtDescIdDesc(String ownerId, Pageable pageable);
}
