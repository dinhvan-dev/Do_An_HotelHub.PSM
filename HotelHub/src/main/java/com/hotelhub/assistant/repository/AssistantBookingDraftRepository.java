package com.hotelhub.assistant.repository;

import com.hotelhub.assistant.domain.AssistantBookingDraft;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

public interface AssistantBookingDraftRepository extends JpaRepository<AssistantBookingDraft, String> {
    Optional<AssistantBookingDraft> findByIdAndOwnerId(String id, String ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AssistantBookingDraft> findOneByIdAndOwnerId(String id, String ownerId);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO assistant_booking_drafts
                (id, owner_id, room_type_id, room_type_name, check_in_date, check_out_date, adults, children,
                 base_price_per_night, expires_at)
            VALUES (:id, :owner, :roomType, :roomName, :checkIn, :checkOut, :adults, :children, :rate, :expires)
            ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("id") String id, @Param("owner") String owner, @Param("roomType") String roomType,
                        @Param("roomName") String roomName, @Param("checkIn") LocalDate checkIn,
                        @Param("checkOut") LocalDate checkOut, @Param("adults") int adults,
                        @Param("children") int children, @Param("rate") BigDecimal rate, @Param("expires") Instant expires);
}
