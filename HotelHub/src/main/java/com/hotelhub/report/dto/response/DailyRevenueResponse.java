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

    /** Tổng doanh thu thực thu trong ngày (từ bảng payments) */
    private BigDecimal revenue;

    /** Tỷ lệ lấp đầy phòng trong ngày (%) */
    private double occupancyRate;

    /** Số phòng đã bán (checked-in hoặc confirmed) trong ngày */
    private long roomsSold;
}
