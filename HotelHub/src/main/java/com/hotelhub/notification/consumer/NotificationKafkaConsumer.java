package com.hotelhub.notification.consumer;

import com.hotelhub.booking.config.BookingKafkaConfig;
import com.hotelhub.booking.event.BookingCancelledEvent;
import com.hotelhub.booking.event.BookingCheckedInEvent;
import com.hotelhub.booking.event.BookingCheckedOutEvent;
import com.hotelhub.booking.event.BookingCreatedEvent;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumer lắng nghe toàn bộ vòng đời sự kiện đặt phòng từ Kafka
 * để kích hoạt thông báo (Email/SMS/Push) cho khách hàng một cách bất đồng bộ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@KafkaListener(
        topics = BookingKafkaConfig.TOPIC_BOOKING_EVENTS,
        groupId = "${spring.kafka.consumer.group-id:hotelhub-notification-group}",
        containerFactory = "kafkaListenerContainerFactory"
)
public class NotificationKafkaConsumer {

    private final GuestRepository guestRepository;

    @KafkaHandler
    public void onBookingCreated(BookingCreatedEvent event) {
        String recipient = resolveGuestRecipient(event.getGuestId());
        log.info("[NotificationConsumer] [CREATED] Mã đơn: {} | Trạng thái: {} | Nhận/Trả: {} -> {} | Tổng: {} | Gửi tới: {}",
                event.getBookingCode(),
                event.getStatus(),
                event.getCheckInDate(),
                event.getCheckOutDate(),
                event.getTotalAmount(),
                recipient);
    }

    @KafkaHandler
    public void onBookingCheckedIn(BookingCheckedInEvent event) {
        String recipient = resolveGuestRecipient(event.getGuestId());
        log.info("[NotificationConsumer] [CHECKED_IN] Mã đơn: {} | Số phòng được gán: {} | Chào mừng khách: {}",
                event.getBookingCode(),
                event.getAssignedRoomIds() != null ? event.getAssignedRoomIds().size() : 0,
                recipient);
    }

    @KafkaHandler
    public void onBookingCheckedOut(BookingCheckedOutEvent event) {
        String recipient = resolveGuestRecipient(event.getGuestId());
        log.info("[NotificationConsumer] [CHECKED_OUT] Mã đơn: {} | Số đêm: {} | Tổng hóa đơn: {} | Gửi hóa đơn & thư cảm ơn tới: {}",
                event.getBookingCode(),
                event.getTotalNights(),
                event.getFinalTotalAmount(),
                recipient);
    }

    @KafkaHandler
    public void onBookingCancelled(BookingCancelledEvent event) {
        String recipient = resolveGuestRecipient(event.getGuestId());
        log.info("[NotificationConsumer] [CANCELLED] Mã đơn: {} | Lý do: {} | Cọc ghi nhận: {} | Thông báo hủy tới: {}",
                event.getBookingCode(),
                event.getCancelReason(),
                event.getDepositAmount(),
                recipient);
    }

    @KafkaHandler(isDefault = true)
    public void onUnknownEvent(Object payload) {
        log.warn("[NotificationConsumer] Nhận được sự kiện không xác định trên topic {}: {}",
                BookingKafkaConfig.TOPIC_BOOKING_EVENTS, payload);
    }

    private String resolveGuestRecipient(String guestId) {
        if (guestId == null || guestId.isBlank()) {
            return "unknown-guest";
        }
        return guestRepository.findByIdAndDeletedFalse(guestId)
                .map(this::formatGuestContact)
                .orElse("guestId=" + guestId);
    }

    private String formatGuestContact(Guest guest) {
        String contact = guest.getEmail() != null && !guest.getEmail().isBlank()
                ? guest.getEmail()
                : guest.getPhoneNumber();
        return guest.getFullName() + " <" + contact + ">";
    }
}
