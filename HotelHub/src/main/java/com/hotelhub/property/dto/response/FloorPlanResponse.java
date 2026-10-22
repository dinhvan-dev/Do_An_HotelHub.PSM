package com.hotelhub.property.dto.response;
import java.util.List;
public record FloorPlanResponse(
        Integer floor,              // Số tầng (Tầng 1, Tầng 2,...)
        int totalRooms,             // Tổng số phòng của tầng đó
        List<RoomResponse> rooms    // Danh sách các phòng thuộc tầng đó
) {}