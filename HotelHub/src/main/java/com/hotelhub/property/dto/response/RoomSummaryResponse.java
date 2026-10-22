package com.hotelhub.property.dto.response;
public record RoomSummaryResponse(
        long totalRooms,        // Tổng số phòng toàn khách sạn
        long vacantClean,      // Số phòng trống sạch (sẵn sàng đón khách)
        long occupied,         // Số phòng đang có khách ở
        long vacantDirty,      // Số phòng bẩn (chờ dọn dẹp)
        long maintenance,      // Số phòng đang hỏng / bảo trì
        double occupancyRate   // Tỷ lệ lấp đầy phòng (%)
) {}