package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.dto.request.RoomStatusUpdateRequest;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.response.RoomResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface RoomService {

    RoomResponse createRoom(RoomRequest request);

    RoomResponse updateRoom(UUID id, RoomRequest request);

    RoomResponse updateRoomStatus(UUID id, RoomStatusUpdateRequest request);

    RoomResponse getRoomById(UUID id);

    RoomResponse getRoomByNumber(String roomNumber);

    PageResponse<RoomResponse> searchRooms(RoomStatus status, Integer floor, UUID roomTypeId, Pageable pageable);

    List<RoomResponse> getAvailableRoomsByRoomType(UUID roomTypeId);

    void deleteRoom(UUID id);
}