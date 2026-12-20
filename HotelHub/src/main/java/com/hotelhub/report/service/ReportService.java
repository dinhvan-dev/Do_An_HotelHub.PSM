package com.hotelhub.report.service;

import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import com.hotelhub.report.dto.response.DailyRevenueResponse;
import com.hotelhub.report.dto.response.RevenueMetricsResponse;
import com.hotelhub.report.dto.response.RoomTypeRevenueResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReportService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final PaymentRepository paymentRepository;
    private final BookingChargeRepository chargeRepository;
    private final BookingRepository bookingRepository;
    private final RoomRepository roomRepository;
    private final RoomTypeRepository roomTypeRepository;

    public RevenueMetricsResponse getOverviewMetrics(int days) {
        LocalDate end = LocalDate.now(ZONE).plusDays(1);
        LocalDate start = end.minusDays(Math.max(1, days));
        Period current = new Period();
        Period previous = new Period();
        load(start, end, current, previous);
        Instant since = start.atStartOfDay(ZONE).toInstant();
        Instant until = end.atStartOfDay(ZONE).toInstant();

        return RevenueMetricsResponse.builder()
                .totalRevenue(current.revenue())
                .roomRevenue(current.rooms.amount)
                .serviceRevenue(current.extras)
                .netPayments(current.netPayments)
                .totalNightsSold(current.rooms.nights)
                .availableRoomNights(current.capacity)
                .occupancyRate(current.occupancy())
                .adr(average(current.rooms.amount, current.rooms.nights))
                .revPar(average(current.rooms.amount, current.capacity))
                .revenueGrowth(previous.revenue().signum() == 0 ? null :
                        current.revenue().subtract(previous.revenue()).movePointRight(2)
                                .divide(previous.revenue(), 2, RoundingMode.HALF_UP).doubleValue())
                .occupancyGrowth(previous.occupancy() == 0 ? null :
                        Math.round((current.occupancy() - previous.occupancy()) * 100) / 100.0)
                .totalBookings(bookingRepository.countByDeletedFalseAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(since, until))
                .cancelledBookings(bookingRepository.countByDeletedFalseAndStatusAndCancelledAtGreaterThanEqualAndCancelledAtLessThan(
                        BookingStatus.CANCELLED, since, until))
                .daily(current.daily)
                .roomTypes(breakdown(current))
                .build();
    }

    public List<DailyRevenueResponse> getDailyReport(int days) {
        return period(days).daily;
    }

    public List<RoomTypeRevenueResponse> getRevenueByRoomType(int days) {
        return breakdown(period(days));
    }

    private Period period(int days) {
        LocalDate end = LocalDate.now(ZONE).plusDays(1);
        Period current = new Period();
        load(end.minusDays(Math.max(1, days)), end, current, null);
        return current;
    }

    // [start, end) theo giờ Việt Nam. Truy vấn chung hai kỳ khi cần so sánh.
    private void load(LocalDate start, LocalDate end, Period current, Period previous) {
        LocalDate from = previous == null ? start : start.minusDays(end.toEpochDay() - start.toEpochDay());
        Map<LocalDate, Day> ledger = new LinkedHashMap<>();
        from.datesUntil(end).forEach(date -> ledger.put(date, new Day()));

        for (Booking stay : bookingRepository.findStaysOverlapping(from, end)) {
            // Chỉ phân bổ các đêm đã đặt thuộc thời gian lưu trú, không tính đêm trả phòng.
            LocalDate first = stay.getCheckInDate().isBefore(from) ? from : stay.getCheckInDate();
            LocalDate last = stay.getCheckOutDate().isAfter(end) ? end : stay.getCheckOutDate();
            if (stay.getActualCheckInDate() != null && stay.getActualCheckInDate().isAfter(first)) {
                first = stay.getActualCheckInDate();
            }
            if (stay.getActualCheckOutDate() != null && stay.getActualCheckOutDate().isBefore(last)) {
                last = stay.getActualCheckOutDate();
            }
            for (BookingItem item : stay.getItems()) {
                if (item.isDeleted()) continue;
                for (LocalDate date = first; date.isBefore(last); date = date.plusDays(1)) {
                    ledger.get(date).rooms.add(1, item.getNightlyRate());
                    if (!date.isBefore(start)) {
                        current.byType.computeIfAbsent(item.getRoomTypeId(), ignored -> new Rooms())
                                .add(1, item.getNightlyRate());
                    }
                }
            }
        }

        Instant until = end.atStartOfDay(ZONE).toInstant();
        for (BookingCharge charge : chargeRepository.findStayExtras(from.atStartOfDay(ZONE).toInstant(), until)) {
            Day day = ledger.get(charge.getCreatedAt().atZone(ZONE).toLocalDate());
            day.extras = day.extras.add(charge.getAmount());
        }
        // Dòng tiền độc lập với ngày lưu trú. Truy vấn ca thu ngân bao gồm cả mốc cuối.
        for (Payment payment : paymentRepository.findShiftPayments(start.atStartOfDay(ZONE).toInstant(), until, null)) {
            if (!payment.getCreatedAt().isBefore(until)) continue;
            Day day = ledger.get(payment.getCreatedAt().atZone(ZONE).toLocalDate());
            BigDecimal amount = payment.getAmount();
            day.netPayments = day.netPayments.add(payment.getPaymentType() == PaymentType.REFUND ? amount.negate() : amount);
        }

        long active = roomRepository.countByActiveTrueAndDeletedFalse();
        long maintenance = roomRepository.countByActiveTrueAndDeletedFalseAndStatus(RoomStatus.MAINTENANCE);
        LocalDate today = end.minusDays(1);
        for (var entry : ledger.entrySet()) {
            LocalDate date = entry.getKey();
            Day day = entry.getValue();
            // Không suy ngược lịch sử bảo trì từ trạng thái hiện tại.
            long capacity = date.equals(today) ? active - maintenance : active;
            Period period = date.isBefore(start) ? previous : current;
            period.rooms.add(day.rooms.nights, day.rooms.amount);
            period.capacity += capacity;
            period.extras = period.extras.add(day.extras);
            period.netPayments = period.netPayments.add(day.netPayments);
            if (period == current) {
                current.daily.add(DailyRevenueResponse.builder()
                        .date(date.toString()).roomsSold(day.rooms.nights).availableRooms(capacity)
                        .roomRevenue(day.rooms.amount).serviceRevenue(day.extras)
                        .revenue(day.rooms.amount.add(day.extras)).netPayments(day.netPayments)
                        .occupancyRate(occupancy(day.rooms.nights, capacity)).build());
            }
        }
    }

    private List<RoomTypeRevenueResponse> breakdown(Period period) {
        if (period.byType.isEmpty()) return List.of();
        Map<String, RoomType> types = new HashMap<>();
        roomTypeRepository.findAllById(period.byType.keySet()).forEach(type -> types.put(type.getId(), type));
        return period.byType.entrySet().stream().map(entry -> {
            RoomType type = types.get(entry.getKey());
            Rooms rooms = entry.getValue();
            return RoomTypeRevenueResponse.builder()
                    .roomTypeId(entry.getKey())
                    .roomTypeCode(type == null ? null : type.getCode())
                    .roomTypeName(type == null ? "Hạng phòng đã xóa" : type.getName())
                    .totalRevenue(rooms.amount)
                    .totalNightsSold(rooms.nights)
                    .occupancyRate(period.rooms.amount.signum() == 0 ? 0 :
                            rooms.amount.movePointRight(2).divide(period.rooms.amount, 2, RoundingMode.HALF_UP).doubleValue())
                    .build();
        }).sorted(Comparator.comparing(RoomTypeRevenueResponse::getTotalRevenue).reversed()).toList();
    }

    private static BigDecimal average(BigDecimal revenue, long nights) {
        return nights == 0 ? BigDecimal.ZERO : revenue.divide(BigDecimal.valueOf(nights), 0, RoundingMode.HALF_UP);
    }

    private static double occupancy(long nights, long capacity) {
        return capacity == 0 ? 0 : Math.min(100, 100.0 * nights / capacity);
    }

    private static class Rooms {
        long nights;
        BigDecimal amount = BigDecimal.ZERO;

        void add(long count, BigDecimal revenue) {
            nights += count;
            amount = amount.add(revenue);
        }
    }

    private static class Day {
        final Rooms rooms = new Rooms();
        BigDecimal extras = BigDecimal.ZERO;
        BigDecimal netPayments = BigDecimal.ZERO;
    }

    private static class Period extends Day {
        long capacity;
        final Map<String, Rooms> byType = new HashMap<>();
        final List<DailyRevenueResponse> daily = new ArrayList<>();

        BigDecimal revenue() { return rooms.amount.add(extras); }
        double occupancy() { return ReportService.occupancy(rooms.nights, capacity); }
    }
}
