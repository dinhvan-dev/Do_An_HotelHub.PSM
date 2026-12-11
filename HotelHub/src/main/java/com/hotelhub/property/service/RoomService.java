package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.request.RoomStatusUpdateRequest;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.response.FloorPlanResponse;
import com.hotelhub.property.dto.response.PublicRoomShowcaseResponse;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.dto.response.RoomSummaryResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface RoomService {

    RoomResponse createRoom(RoomRequest request);

    RoomResponse updateRoom(String id, RoomRequest request);

    RoomResponse updateRoomStatus(String id, RoomStatusUpdateRequest request);

    RoomResponse getRoomById(String id);

    RoomResponse getRoomByNumber(String roomNumber);

    PageResponse<RoomResponse> searchRooms(RoomStatus status, Integer floor, String roomTypeId, String zoneId, Pageable pageable);

    List<RoomResponse> getAvailableRoomsByRoomType(String roomTypeId);

    void deleteRoom(String id);

    // 1. Lấy sơ đồ phòng theo tầng (có hỗ trợ các bộ lọc tùy chọn)
    List<FloorPlanResponse> getFloorPlan(RoomStatus status, String roomTypeId, Integer floor);


    // 2. Thống kê tổng quan trạng thái buồng phòng cho Dashboard
    RoomSummaryResponse getRoomSummary();

    // 3. Trưng bày công khai các phòng thực tế (số phòng, tầng, view, bộ ảnh riêng) thuộc 1 Loại phòng
    List<PublicRoomShowcaseResponse> getPublicRoomShowcaseByRoomType(String roomTypeId, RoomViewType viewType);
}
