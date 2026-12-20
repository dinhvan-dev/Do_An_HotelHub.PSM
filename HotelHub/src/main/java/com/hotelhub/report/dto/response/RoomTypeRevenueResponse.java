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

    /** Tiền phòng của các đêm thuộc kỳ báo cáo. */
    private BigDecimal totalRevenue;

    /** Tổng số đêm đã bán của hạng phòng */
    private long totalNightsSold;

    /** Tỷ trọng trong doanh thu phòng (%), giữ tên trường cũ cho API. */
    private double occupancyRate;
}
