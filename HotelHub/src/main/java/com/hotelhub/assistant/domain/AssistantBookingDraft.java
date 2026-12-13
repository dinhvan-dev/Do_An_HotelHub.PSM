package com.hotelhub.assistant.domain;

import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.booking.dto.request.BookingItemRequest;
import com.hotelhub.common.exception.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
@Entity
@Table(name = "assistant_booking_drafts")
public class AssistantBookingDraft {
    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "owner_id", nullable = false, length = 128)
    private String ownerId;

    @Column(name = "room_type_id", nullable = false, length = 128)
    private String roomTypeId;

    @Column(name = "room_type_name", nullable = false, columnDefinition = "text")
    private String roomTypeName;

    @Column(name = "check_in_date", nullable = false)
    private LocalDate checkInDate;

    @Column(name = "check_out_date", nullable = false)
    private LocalDate checkOutDate;

    @Column(nullable = false)
    private int adults;

    @Column(nullable = false)
    private int children;

    @Column(name = "base_price_per_night", nullable = false, precision = 14, scale = 2)
    private BigDecimal basePricePerNight;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "booking_id", unique = true)
    private String bookingId;

    public void requireOpen() {
        if (!expiresAt.isAfter(Instant.now())) {
            throw new BusinessException(AssistantErrorCode.DRAFT_NOT_FOUND);
        }
    }

    public boolean matches(String type, LocalDate checkIn, LocalDate checkOut, Integer adultCount, Integer childCount) {
        return roomTypeId.equals(type) && checkInDate.equals(checkIn) && checkOutDate.equals(checkOut)
                && Objects.equals(adults, adultCount) && Objects.equals(children, childCount);
    }

    public void requireMatchingStay(LocalDate checkIn, LocalDate checkOut, List<BookingItemRequest> items) {
        if (items == null || items.size() != 1) {
            throw new BusinessException(AssistantErrorCode.DRAFT_SELECTION_CHANGED);
        }
        var item = items.getFirst();
        if (item == null || item.getRoomId() != null || !Objects.equals(1, item.getQuantity())
                || !matches(item.getRoomTypeId(), checkIn, checkOut, item.getAdults(), item.getChildren())) {
            throw new BusinessException(AssistantErrorCode.DRAFT_SELECTION_CHANGED);
        }
    }

    public void confirm(String bookingId) {
        this.bookingId = Objects.requireNonNull(bookingId);
    }
}
