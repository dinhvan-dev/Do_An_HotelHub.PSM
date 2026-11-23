package com.hotelhub.report.dto.response;

import lombok.*;

import java.math.BigDecimal;

/**
 * DTO phân bổ doanh thu theo từng hạng phòng (Room Type).
 * Được trả về dạng mảng bởi GET /api/v1/reports/revenue-by-room-type
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RoomTypeRevenueResponse {

    /** ID của hạng phòng */
    private String roomTypeId;

    /** Mã hạng phòng (VD: STD, DLX, SUT) */
    private String roomTypeCode;

    /** Tên hạng phòng */
    private String roomTypeName;

    /** Tổng doanh thu từ hạng phòng này (SUM subtotal của booking_items) */
    private BigDecimal totalRevenue;

    /** Tổng số đêm đã bán của hạng phòng */
    private long totalNightsSold;

    /** Tỷ lệ đóng góp vào tổng doanh thu khách sạn (%) */
    private double occupancyRate;
}
