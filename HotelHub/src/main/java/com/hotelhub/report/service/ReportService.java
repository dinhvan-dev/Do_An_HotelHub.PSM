package com.hotelhub.report.service;

import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import com.hotelhub.report.dto.response.DailyRevenueResponse;
import com.hotelhub.report.dto.response.RevenueMetricsResponse;
import com.hotelhub.report.dto.response.RoomTypeRevenueResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService {

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final RoomRepository roomRepository;
    private final RoomTypeRepository roomTypeRepository;

    private static final ZoneId ZONE_VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    // =========================================================================
    // 1. TỔNG QUAN KPI (GET /api/v1/reports/revenue)
    // =========================================================================

    /**
     * Tính toán tất cả chỉ số KPI quan trọng:
     * ADR, RevPAR, Occupancy Rate, Total Revenue, Bookings.
     *
     * @param days Số ngày nhìn lại (mặc định 30 ngày gần nhất)
     */
    public RevenueMetricsResponse getOverviewMetrics(int days) {
        LocalDate today = LocalDate.now(ZONE_VN);
        LocalDate fromDate = today.minusDays(days);
        Instant fromInstant = fromDate.atStartOfDay(ZONE_VN).toInstant();
        Instant toInstant = today.plusDays(1).atStartOfDay(ZONE_VN).toInstant();

        // --- Doanh thu thực thu trong kỳ ---
        BigDecimal totalRevenue = calcNetRevenue(fromInstant, toInstant);

        // --- Doanh thu kỳ trước (so sánh tăng trưởng) ---
        Instant prevFromInstant = fromDate.minusDays(days).atStartOfDay(ZONE_VN).toInstant();
        BigDecimal prevRevenue = calcNetRevenue(prevFromInstant, fromInstant);
        Double revenueGrowth = calcGrowthPercent(prevRevenue, totalRevenue);

        // --- Tổng số đêm đã bán & ADR từ booking_items ---
        long[] nightsAndRooms = calcNightsAndRoomsSold(fromDate, today);
        long totalNightsSold = nightsAndRooms[0];

        BigDecimal adr = BigDecimal.ZERO;
        if (totalNightsSold > 0 && totalRevenue.compareTo(BigDecimal.ZERO) > 0) {
            adr = totalRevenue.divide(BigDecimal.valueOf(totalNightsSold), 0, RoundingMode.HALF_UP);
        }

        // --- Tỷ lệ lấp đầy ---
        long totalRooms = roomRepository.countByDeletedFalse();
        double occupancyRate = 0.0;
        if (totalRooms > 0 && days > 0) {
            // Số phòng-đêm khả dụng = tổng phòng × số ngày
            long availableRoomNights = totalRooms * days;
            occupancyRate = Math.min(100.0,
                    (double) totalNightsSold / availableRoomNights * 100.0);
        }

        // --- Kỳ trước: occupancy ---
        long[] prevNightsRooms = calcNightsAndRoomsSold(fromDate.minusDays(days), fromDate);
        double prevOccupancy = 0.0;
        if (totalRooms > 0 && days > 0) {
            prevOccupancy = Math.min(100.0,
                    (double) prevNightsRooms[0] / (totalRooms * days) * 100.0);
        }
        Double occupancyGrowth = prevOccupancy == 0.0 ? null
                : (occupancyRate - prevOccupancy);

        // --- RevPAR = ADR × occupancyRate/100 ---
        BigDecimal revPar = adr.multiply(BigDecimal.valueOf(occupancyRate / 100.0))
                .setScale(0, RoundingMode.HALF_UP);

        // --- Thống kê đơn hàng ---
        long totalBookings = bookingRepository.count();
        long cancelledBookings = bookingRepository
                .findAll()
                .stream()
                .filter(b -> BookingStatus.CANCELLED.equals(b.getStatus()))
                .count();

        return RevenueMetricsResponse.builder()
                .totalRevenue(totalRevenue)
                .occupancyRate(round2(occupancyRate))
                .adr(adr)
                .revPar(revPar)
                .totalBookings(totalBookings)
                .cancelledBookings(cancelledBookings)
                .revenueGrowth(revenueGrowth)
                .occupancyGrowth(occupancyGrowth != null ? round2(occupancyGrowth) : null)
                .build();
    }

    // =========================================================================
    // 2. CHUỖI THỜI GIAN NGÀY (GET /api/v1/reports/occupancy)
    // =========================================================================

    /**
     * Trả về mảng doanh thu + công suất theo từng ngày trong khoảng thời gian.
     *
     * @param days Số ngày nhìn lại
     */
    public List<DailyRevenueResponse> getDailyReport(int days) {
        LocalDate today = LocalDate.now(ZONE_VN);
        LocalDate fromDate = today.minusDays(days - 1);
        long totalRooms = Math.max(1, roomRepository.countByDeletedFalse());

        List<DailyRevenueResponse> result = new ArrayList<>();

        for (LocalDate date = fromDate; !date.isAfter(today); date = date.plusDays(1)) {
            Instant dayStart = date.atStartOfDay(ZONE_VN).toInstant();
            Instant dayEnd   = date.plusDays(1).atStartOfDay(ZONE_VN).toInstant();

            // Doanh thu trong ngày
            BigDecimal dayRevenue = calcNetRevenue(dayStart, dayEnd);

            // Số phòng đã bán trong ngày
            long roomsSold = calcNightsAndRoomsSoldForDay(date);

            double occupancy = Math.min(100.0, (double) roomsSold / totalRooms * 100.0);

            result.add(DailyRevenueResponse.builder()
                    .date(date.format(DATE_FMT))
                    .revenue(dayRevenue)
                    .occupancyRate(round2(occupancy))
                    .roomsSold(roomsSold)
                    .build());
        }

        return result;
    }

    // =========================================================================
    // 3. DOANH THU THEO HẠNG PHÒNG (GET /api/v1/reports/revenue-by-room-type)
    // =========================================================================

    /**
     * Phân bổ doanh thu + số đêm đã bán theo từng hạng phòng.
     */
    public List<RoomTypeRevenueResponse> getRevenueByRoomType() {
        // Lấy tất cả booking_items từ các đơn không bị xóa (trừ CANCELLED)
        List<Object[]> raw = roomTypeRepository.findAllByDeletedFalse()
                .stream()
                .map(rt -> {
                    // Tính tổng subtotal của tất cả booking_items thuộc hạng phòng này
                    BigDecimal revenue = calcRevenueByRoomType(rt.getRoomTypeId());
                    long nights = calcNightsSoldByRoomType(rt.getRoomTypeId());
                    return new Object[]{rt, revenue, nights};
                })
                .filter(arr -> ((BigDecimal) arr[1]).compareTo(BigDecimal.ZERO) > 0
                        || (long) arr[2] > 0)
                .sorted(Comparator.comparing(arr -> ((BigDecimal) arr[1]),
                        Comparator.reverseOrder()))
                .collect(Collectors.toList());

        // Tổng doanh thu toàn khách sạn để tính %
        BigDecimal grandTotal = raw.stream()
                .map(arr -> (BigDecimal) arr[1])
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return raw.stream().map(arr -> {
            var rt = (com.hotelhub.property.domain.RoomType) arr[0];
            BigDecimal revenue = (BigDecimal) arr[1];
            long nights = (long) arr[2];

            double share = grandTotal.compareTo(BigDecimal.ZERO) == 0 ? 0.0
                    : revenue.divide(grandTotal, 4, RoundingMode.HALF_UP)
                             .doubleValue() * 100.0;

            return RoomTypeRevenueResponse.builder()
                    .roomTypeId(rt.getRoomTypeId())
                    .roomTypeCode(rt.getCode())
                    .roomTypeName(rt.getName())
                    .totalRevenue(revenue)
                    .totalNightsSold(nights)
                    .occupancyRate(round2(share))
                    .build();
        }).collect(Collectors.toList());
    }

    // =========================================================================
    // PRIVATE HELPERS
    // =========================================================================

    /**
     * Tổng doanh thu thực thu (đã trừ hoàn tiền) trong khoảng thời gian.
     */
    private BigDecimal calcNetRevenue(Instant from, Instant to) {
        return paymentRepository.findShiftPayments(from, to, null)
                .stream()
                .map(p -> PaymentType.REFUND.equals(p.getPaymentType())
                        ? p.getAmount().negate()
                        : p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .max(BigDecimal.ZERO);
    }

    /**
     * Tổng số phòng-đêm đã bán trong khoảng [fromDate, toDate).
     * [0] = tổng đêm, [1] = số phòng riêng biệt (unused, reserved for future)
     */
    private long[] calcNightsAndRoomsSold(LocalDate fromDate, LocalDate toDate) {
        List<com.hotelhub.booking.domain.Booking> bookings = bookingRepository.findAll()
                .stream()
                .filter(b -> !b.isDeleted()
                        && !BookingStatus.CANCELLED.equals(b.getStatus())
                        && b.getCheckInDate() != null
                        && b.getCheckOutDate() != null
                        && b.getCheckInDate().isBefore(toDate)
                        && b.getCheckOutDate().isAfter(fromDate))
                .toList();

        long totalNights = bookings.stream()
                .flatMap(b -> b.getItems().stream())
                .filter(bi -> !bi.isDeleted())
                .mapToLong(bi -> {
                    // Clip đêm trong đúng khoảng báo cáo
                    LocalDate start = bi.getBooking().getCheckInDate().isBefore(fromDate)
                            ? fromDate : bi.getBooking().getCheckInDate();
                    LocalDate end = bi.getBooking().getCheckOutDate().isAfter(toDate)
                            ? toDate : bi.getBooking().getCheckOutDate();
                    return Math.max(0, start.until(end, java.time.temporal.ChronoUnit.DAYS));
                })
                .sum();

        return new long[]{totalNights, bookings.size()};
    }

    /** Đếm số phòng đang được ở trong 1 ngày cụ thể. */
    private long calcNightsAndRoomsSoldForDay(LocalDate date) {
        return bookingRepository.findAll()
                .stream()
                .filter(b -> !b.isDeleted()
                        && !BookingStatus.CANCELLED.equals(b.getStatus())
                        && b.getCheckInDate() != null
                        && !b.getCheckInDate().isAfter(date)
                        && b.getCheckOutDate() != null
                        && b.getCheckOutDate().isAfter(date))
                .flatMap(b -> b.getItems().stream())
                .filter(bi -> !bi.isDeleted())
                .count();
    }

    /** Tổng subtotal các booking_item của 1 hạng phòng (không bị hủy). */
    private BigDecimal calcRevenueByRoomType(String roomTypeId) {
        return bookingRepository.findAll()
                .stream()
                .filter(b -> !b.isDeleted() && !BookingStatus.CANCELLED.equals(b.getStatus()))
                .flatMap(b -> b.getItems().stream())
                .filter(bi -> !bi.isDeleted() && roomTypeId.equals(bi.getRoomTypeId()))
                .map(bi -> bi.getSubtotal() != null ? bi.getSubtotal() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Tổng số đêm đã bán của 1 hạng phòng (không bị hủy). */
    private long calcNightsSoldByRoomType(String roomTypeId) {
        return bookingRepository.findAll()
                .stream()
                .filter(b -> !b.isDeleted() && !BookingStatus.CANCELLED.equals(b.getStatus())
                        && b.getCheckInDate() != null && b.getCheckOutDate() != null)
                .flatMap(b -> b.getItems().stream())
                .filter(bi -> !bi.isDeleted() && roomTypeId.equals(bi.getRoomTypeId()))
                .mapToLong(bi -> {
                    LocalDate ci = bi.getBooking().getCheckInDate();
                    LocalDate co = bi.getBooking().getCheckOutDate();
                    return Math.max(0, ci.until(co, java.time.temporal.ChronoUnit.DAYS));
                })
                .sum();
    }

    private Double calcGrowthPercent(BigDecimal prev, BigDecimal current) {
        if (prev == null || prev.compareTo(BigDecimal.ZERO) == 0) return null;
        return current.subtract(prev)
                .divide(prev, 4, RoundingMode.HALF_UP)
                .doubleValue() * 100.0;
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private BigDecimal max(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) >= 0 ? a : b;
    }
}
