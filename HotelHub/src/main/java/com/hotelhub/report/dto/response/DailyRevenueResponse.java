package com.hotelhub.report.dto.response;

import lombok.*;

import java.math.BigDecimal;

/**
 * DTO chuỗi thời gian theo ngày: doanh thu + công suất phòng.
 * Được trả về dạng mảng bởi GET /api/v1/reports/occupancy
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DailyRevenueResponse {

    /** Ngày theo chuẩn ISO-8601 (YYYY-MM-DD) */
    private String date;

    /** Doanh thu phát sinh trong ngày. */
    private BigDecimal revenue;
    private BigDecimal roomRevenue;
    private BigDecimal serviceRevenue;
    private BigDecimal netPayments;
    private long availableRooms;

    /** Tỷ lệ lấp đầy phòng trong ngày (%) */
    private double occupancyRate;

    /** Số đêm phòng đã sử dụng trong ngày. */
    private long roomsSold;
}
