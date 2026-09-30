package com.hotelhub.booking.statemachine;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.exception.BookingErrorCode;
import com.hotelhub.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

@Component
@Slf4j
public class BookingStateValidator {

    private static final Map<BookingStatus, Set<BookingStatus>> VALID_TRANSITIONS;

    static {
        Map<BookingStatus, Set<BookingStatus>> transitions = new EnumMap<>(BookingStatus.class);

        // PENDING: Cho phép CONFIRMED, CANCELLED và cả CHECKED_IN (dành cho khách vãng lai nhận phòng tại quầy)
        transitions.put(BookingStatus.PENDING, EnumSet.of(
                BookingStatus.CONFIRMED,
                BookingStatus.CHECKED_IN,
                BookingStatus.CANCELLED
        ));

        // CONFIRMED: Nhận phòng, Hủy phòng, hoặc Không đến (No-show)
        transitions.put(BookingStatus.CONFIRMED, EnumSet.of(
                BookingStatus.CHECKED_IN,
                BookingStatus.CANCELLED,
                BookingStatus.NO_SHOW
        ));

        // CHECKED_IN: Chỉ có thể Trả phòng
        transitions.put(BookingStatus.CHECKED_IN, EnumSet.of(
                BookingStatus.CHECKED_OUT
        ));

        // Các trạng thái kết thúc (Terminal States) không chuyển đi đâu nữa
        transitions.put(BookingStatus.CHECKED_OUT, Collections.emptySet());
        transitions.put(BookingStatus.CANCELLED, Collections.emptySet());
        transitions.put(BookingStatus.NO_SHOW, Collections.emptySet());

        VALID_TRANSITIONS = Collections.unmodifiableMap(transitions);
    }

    /**
     * Kiểm tra tính hợp lệ của việc chuyển đổi trạng thái.
     * Đảm bảo tính LŨY ĐẲNG (Idempotent): Nếu đơn đã ở targetStatus thì cho qua an toàn, không báo lỗi.
     */
    public void validateTransition(BookingStatus currentStatus, BookingStatus targetStatus) {
        if (currentStatus == null || targetStatus == null) {
            log.warn("[BookingStateValidator] Trạng thái không được null: current={}, target={}", currentStatus, targetStatus);
            throw new BusinessException(BookingErrorCode.INVALID_BOOKING_STATUS_TRANSITION);
        }

        // VÁ LỖI 1: TÍNH LŨY ĐẲNG (Chống lỗi khi Double-click hoặc Webhook retry)
        if (currentStatus == targetStatus) {
            log.debug("[BookingStateValidator] Đơn phòng đã ở trạng thái {}, bỏ qua (Idempotent operation)", currentStatus);
            return; // Cho phép đi qua an toàn, không văng ngoại lệ!
        }

        Set<BookingStatus> allowedTargets = VALID_TRANSITIONS.getOrDefault(currentStatus, Collections.emptySet());

        if (!allowedTargets.contains(targetStatus)) {
            log.error("[BookingStateValidator] Chuyển đổi trạng thái bất hợp lệ: {} -> {}", currentStatus, targetStatus);
            throw new BusinessException(BookingErrorCode.INVALID_BOOKING_STATUS_TRANSITION);
        }

        log.debug("[BookingStateValidator] Chuyển đổi trạng thái hợp lệ: {} -> {}", currentStatus, targetStatus);
    }

    public boolean isTransitionAllowed(BookingStatus currentStatus, BookingStatus targetStatus) {
        if (currentStatus == null || targetStatus == null) {
            return false;
        }
        if (currentStatus == targetStatus) {
            return true; // Trùng trạng thái vẫn coi là hợp lệ (Idempotent)
        }
        return VALID_TRANSITIONS.getOrDefault(currentStatus, Collections.emptySet()).contains(targetStatus);
    }
}