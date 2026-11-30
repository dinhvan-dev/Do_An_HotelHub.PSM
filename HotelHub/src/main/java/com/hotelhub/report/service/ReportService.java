package com.hotelhub.report.service;

import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.property.domain.RoomType;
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
import java.time.temporal.ChronoUnit;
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
     * Tính toán tất cả chỉ số KPI quan trọng (ADR, RevPAR, Occupancy Rate, Total Revenue, Bookings)
     * với số lượng truy vấn SQL tối giản (không gọi findAll() toàn bảng).
     */
    public RevenueMetricsResponse getOverviewMetrics(int days) {
        int safeDays = Math.max(1, days);
        LocalDate today = LocalDate.now(ZONE_VN);
        LocalDate fromDate = today.minusDays(safeDays);
        LocalDate prevFromDate = fromDate.minusDays(safeDays);

        Instant prevFromInstant = prevFromDate.atStartOfDay(ZONE_VN).toInstant();
        Instant fromInstant = fromDate.atStartOfDay(ZONE_VN).toInstant();
        Instant toInstant = today.plusDays(1).atStartOfDay(ZONE_VN).toInstant();

        // 1 query lấy toàn bộ giao dịch hoàn tất cho cả kỳ hiện tại lẫn kỳ trước
        List<Payment> periodPayments = paymentRepository.findShiftPayments(prevFromInstant, toInstant, null);
        BigDecimal totalRevenue = sumNetPaymentsInRange(periodPayments, fromInstant, toInstant);
        BigDecimal prevRevenue = sumNetPaymentsInRange(periodPayments, prevFromInstant, fromInstant);
        Double revenueGrowth = calcGrowthPercent(prevRevenue, totalRevenue);

        // 1 query duy nhất lấy các đơn đặt phòng hoạt động giao thoa trong cả 2 kỳ (kèm items)
        List<Booking> overlappingBookings = bookingRepository.findActiveBookingsOverlapping(prevFromDate, today.plusDays(1));
        long totalNightsSold = countRoomNightsInRange(overlappingBookings, fromDate, today);
        long prevNightsSold = countRoomNightsInRange(overlappingBookings, prevFromDate, fromDate);

        BigDecimal adr = BigDecimal.ZERO;
        if (totalNightsSold > 0 && totalRevenue.compareTo(BigDecimal.ZERO) > 0) {
            adr = totalRevenue.divide(BigDecimal.valueOf(totalNightsSold), 0, RoundingMode.HALF_UP);
        }

        long totalRooms = roomRepository.countByDeletedFalse();
        double occupancyRate = 0.0;
        double prevOccupancy = 0.0;
        if (totalRooms > 0) {
            long availableRoomNights = totalRooms * safeDays;
            occupancyRate = Math.min(100.0, (double) totalNightsSold / availableRoomNights * 100.0);
            prevOccupancy = Math.min(100.0, (double) prevNightsSold / availableRoomNights * 100.0);
        }
        Double occupancyGrowth = prevOccupancy == 0.0 ? null : round2(occupancyRate - prevOccupancy);

        BigDecimal revPar = adr.multiply(BigDecimal.valueOf(occupancyRate / 100.0))
                .setScale(0, RoundingMode.HALF_UP);

        // Đếm trực tiếp dưới DB, loại trừ bản ghi đã xóa mềm (deleted = true)
        long totalBookings = bookingRepository.countByDeletedFalse();
        long cancelledBookings = bookingRepository.countByStatusAndDeletedFalse(BookingStatus.CANCELLED);

        return RevenueMetricsResponse.builder()
                .totalRevenue(totalRevenue)
                .occupancyRate(round2(occupancyRate))
                .adr(adr)
                .revPar(revPar)
                .totalBookings(totalBookings)
                .cancelledBookings(cancelledBookings)
                .revenueGrowth(revenueGrowth != null ? round2(revenueGrowth) : null)
                .occupancyGrowth(occupancyGrowth)
                .build();
    }

    // =========================================================================
    // 2. CHUỖI THỜI GIAN NGÀY (GET /api/v1/reports/occupancy)
    // =========================================================================

    /**
     * Trả về mảng doanh thu + công suất theo từng ngày bằng đúng 2 truy vấn DB tổng (Zero loop queries).
     */
    public List<DailyRevenueResponse> getDailyReport(int days) {
        int safeDays = Math.max(1, days);
        LocalDate today = LocalDate.now(ZONE_VN);
        LocalDate fromDate = today.minusDays(safeDays - 1);
        long totalRooms = Math.max(1, roomRepository.countByDeletedFalse());

        Instant fromInstant = fromDate.atStartOfDay(ZONE_VN).toInstant();
        Instant toInstant = today.plusDays(1).atStartOfDay(ZONE_VN).toInstant();

        // 1 query gom doanh thu theo từng ngày (múi giờ Việt Nam)
        Map<LocalDate, BigDecimal> revenueByDate = new HashMap<>();
        for (Payment p : paymentRepository.findShiftPayments(fromInstant, toInstant, null)) {
            if (p.getCreatedAt() == null) continue;
            LocalDate payDate = p.getCreatedAt().atZone(ZONE_VN).toLocalDate();
            BigDecimal delta = PaymentType.REFUND.equals(p.getPaymentType())
                    ? p.getAmount().negate()
                    : p.getAmount();
            revenueByDate.merge(payDate, delta, BigDecimal::add);
        }

        // 1 query tải toàn bộ đơn giao thoa trong khoảng ngày báo cáo
        List<Booking> overlappingBookings = bookingRepository.findActiveBookingsOverlapping(fromDate, today.plusDays(1));

        List<DailyRevenueResponse> result = new ArrayList<>(safeDays);
        for (LocalDate date = fromDate; !date.isAfter(today); date = date.plusDays(1)) {
            final LocalDate targetDate = date;
            BigDecimal dayRevenue = revenueByDate.getOrDefault(targetDate, BigDecimal.ZERO).max(BigDecimal.ZERO);

            long roomsSold = overlappingBookings.stream()
                    .filter(b -> b.getCheckInDate() != null
                            && b.getCheckOutDate() != null
                            && !b.getCheckInDate().isAfter(targetDate)
                            && b.getCheckOutDate().isAfter(targetDate))
                    .flatMap(b -> b.getItems().stream())
                    .filter(bi -> !bi.isDeleted())
                    .count();

            double occupancy = Math.min(100.0, (double) roomsSold / totalRooms * 100.0);

            result.add(DailyRevenueResponse.builder()
                    .date(targetDate.format(DATE_FMT))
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
     * Phân bổ doanh thu + số đêm đã bán theo từng loại phòng (1 query gom Booking + 1 query RoomType).
     */
    public List<RoomTypeRevenueResponse> getRevenueByRoomType() {
        List<Booking> activeBookings = bookingRepository.findAllActiveNonCancelledWithItems();

        Map<String, BigDecimal> revenueByRoomType = new HashMap<>();
        Map<String, Long> nightsByRoomType = new HashMap<>();

        for (Booking b : activeBookings) {
            long nights = (b.getCheckInDate() != null && b.getCheckOutDate() != null)
                    ? Math.max(0, ChronoUnit.DAYS.between(b.getCheckInDate(), b.getCheckOutDate()))
                    : 0;
            for (BookingItem bi : b.getItems()) {
                if (bi.isDeleted() || bi.getRoomTypeId() == null) continue;
                BigDecimal subtotal = bi.getSubtotal() != null ? bi.getSubtotal() : BigDecimal.ZERO;
                revenueByRoomType.merge(bi.getRoomTypeId(), subtotal, BigDecimal::add);
                nightsByRoomType.merge(bi.getRoomTypeId(), nights, Long::sum);
            }
        }

        List<RoomType> roomTypes = roomTypeRepository.findAllByDeletedFalse();
        List<Object[]> raw = roomTypes.stream()
                .map(rt -> {
                    BigDecimal revenue = revenueByRoomType.getOrDefault(rt.getRoomTypeId(), BigDecimal.ZERO);
                    long nights = nightsByRoomType.getOrDefault(rt.getRoomTypeId(), 0L);
                    return new Object[]{rt, revenue, nights};
                })
                .filter(arr -> ((BigDecimal) arr[1]).compareTo(BigDecimal.ZERO) > 0 || (long) arr[2] > 0)
                .sorted(Comparator.comparing(arr -> (BigDecimal) arr[1], Comparator.reverseOrder()))
                .collect(Collectors.toList());

        BigDecimal grandTotal = raw.stream()
                .map(arr -> (BigDecimal) arr[1])
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return raw.stream().map(arr -> {
            RoomType rt = (RoomType) arr[0];
            BigDecimal revenue = (BigDecimal) arr[1];
            long nights = (long) arr[2];

            double share = grandTotal.compareTo(BigDecimal.ZERO) == 0 ? 0.0
                    : revenue.divide(grandTotal, 4, RoundingMode.HALF_UP).doubleValue() * 100.0;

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

    private BigDecimal sumNetPaymentsInRange(List<Payment> payments, Instant from, Instant to) {
        return payments.stream()
                .filter(p -> p.getCreatedAt() != null
                        && !p.getCreatedAt().isBefore(from)
                        && p.getCreatedAt().isBefore(to))
                .map(p -> PaymentType.REFUND.equals(p.getPaymentType())
                        ? p.getAmount().negate()
                        : p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .max(BigDecimal.ZERO);
    }

    private long countRoomNightsInRange(List<Booking> bookings, LocalDate fromDate, LocalDate toDate) {
        return bookings.stream()
                .filter(b -> b.getCheckInDate() != null
                        && b.getCheckOutDate() != null
                        && b.getCheckInDate().isBefore(toDate)
                        && b.getCheckOutDate().isAfter(fromDate))
                .flatMap(b -> b.getItems().stream())
                .filter(bi -> !bi.isDeleted())
                .mapToLong(bi -> {
                    LocalDate start = bi.getBooking().getCheckInDate().isBefore(fromDate)
                            ? fromDate : bi.getBooking().getCheckInDate();
                    LocalDate end = bi.getBooking().getCheckOutDate().isAfter(toDate)
                            ? toDate : bi.getBooking().getCheckOutDate();
                    return Math.max(0, ChronoUnit.DAYS.between(start, end));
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
}
