package com.hotelhub.report.dto.response;

import lombok.*;

import java.math.BigDecimal;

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

    /** Tổng doanh thu thực thu (đã trừ hoàn tiền) trong kỳ */
    private BigDecimal totalRevenue;

    /** Tỷ lệ lấp đầy phòng (%) = số phòng đã bán / tổng số phòng × 100 */
    private double occupancyRate;

    /** ADR – Average Daily Rate: Giá phòng trung bình mỗi đêm */
    private BigDecimal adr;

    /** RevPAR – Revenue Per Available Room = ADR × occupancyRate/100 */
    private BigDecimal revPar;

    /** Tổng số đơn đặt phòng (không bao gồm đã xóa) */
    private long totalBookings;

    /** Số đơn bị hủy */
    private long cancelledBookings;

    /**
     * Tỷ lệ tăng trưởng doanh thu so với kỳ trước (%).
     * Giá trị dương = tăng, âm = giảm.
     * Null nếu không có dữ liệu kỳ trước.
     */
    private Double revenueGrowth;

    /** Tỷ lệ thay đổi công suất so với kỳ trước (%) */
    private Double occupancyGrowth;
}
