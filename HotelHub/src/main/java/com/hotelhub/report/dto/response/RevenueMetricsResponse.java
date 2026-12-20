package com.hotelhub.report.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * DTO tổng hợp các chỉ số KPI quan trọng nhất của khách sạn.
 * Được trả về bởi GET /api/v1/reports/revenue
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RevenueMetricsResponse {

    /** Doanh thu phát sinh theo ngày lưu trú và ngày ghi nhận dịch vụ. */
    private BigDecimal totalRevenue;
    private BigDecimal roomRevenue;
    private BigDecimal serviceRevenue;
    private long totalNightsSold;
    private long availableRoomNights;

    /** Tiền đã thu trừ hoàn tiền theo ngày giao dịch, bao gồm tiền cọc. */
    private BigDecimal netPayments;

    private List<DailyRevenueResponse> daily;
    private List<RoomTypeRevenueResponse> roomTypes;

    /** Tỷ lệ lấp đầy phòng (%) = số phòng đã bán / tổng số phòng × 100 */
    private double occupancyRate;

    /** ADR – Average Daily Rate: Giá phòng trung bình mỗi đêm */
    private BigDecimal adr;

    /** Doanh thu phòng chia cho tổng đêm phòng có thể bán. */
    private BigDecimal revPar;

    /** Đơn được tạo trong kỳ, trừ đơn đã xóa. */
    private long totalBookings;

    /** Số đơn bị hủy trong kỳ. */
    private long cancelledBookings;

    /**
     * Tỷ lệ tăng trưởng doanh thu so với kỳ trước (%).
     * Giá trị dương = tăng, âm = giảm.
     * Null nếu không có dữ liệu kỳ trước.
     */
    private Double revenueGrowth;

    /** Chênh lệch công suất so với kỳ trước (điểm phần trăm). */
    private Double occupancyGrowth;
}
