package com.hotelhub.booking.domain;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.exception.CommonErrorCode;
import java.time.*;
import java.time.format.DateTimeFormatter;

public final class CheckInPolicy {
    private CheckInPolicy() {}

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Duration GRACE = Duration.ofHours(2);
    private static final Duration REMINDER = Duration.ofHours(1);
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy").withZone(ZONE);
    public static final String EXPIRED = "Đơn đã bị hủy do quá hạn nhận phòng. Khoản đã thanh toán không được hoàn lại.";

    public static Instant arrival(LocalDate date, LocalTime time) {
        return date.atTime(time == null ? LocalTime.of(14, 0) : time).atZone(ZONE).toInstant();
    }

    public static Instant deadline(LocalDate date, LocalTime time) {
        return date == null ? null : arrival(date, time).plus(GRACE);
    }

    public static boolean expired(Booking booking, Instant now) {
        return booking.getCheckInDate() != null && !now.isBefore(
                deadline(booking.getCheckInDate(), booking.getExpectedCheckInTime()));
    }

    public static void requireOpen(LocalDate date, LocalTime time) {
        if (date != null && !Instant.now().isBefore(deadline(date, time))) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST,
                    "Đã quá hạn nhận phòng. Vui lòng chọn giờ nhận phòng khác.");
        }
    }

    public static String notice(BookingStatus status, LocalDate date, LocalTime time, Instant now, boolean remindersOnly) {
        if (status == BookingStatus.NO_SHOW) return EXPIRED;
        if (date == null || status != BookingStatus.CONFIRMED && status != BookingStatus.PENDING) return null;
        Instant start = arrival(date, time);
        Instant deadline = start.plus(GRACE);
        if (!now.isBefore(deadline)) return "Đã quá hạn nhận phòng. Hệ thống sẽ hủy đơn và không hoàn tiền.";
        boolean soon = !now.isBefore(start.minus(REMINDER));
        if (remindersOnly && !soon) return null;
        String title = !now.isBefore(start) ? "Đã đến giờ nhận phòng. "
                : (soon ? "Sắp đến giờ nhận phòng lúc " : "Giờ nhận phòng dự kiến là ") + DISPLAY.format(start) + ". ";
        return title + "Vui lòng nhận phòng trước " + DISPLAY.format(deadline)
                + " (giờ Việt Nam). Quá hạn, đơn sẽ bị hủy và khoản đã thanh toán sẽ không được hoàn lại.";
    }
}
