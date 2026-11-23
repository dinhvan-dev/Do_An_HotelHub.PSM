package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.dto.request.roomtype.RoomTypeCreateRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeUpdateRequest;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

public interface RoomTypeService {

    RoomTypeResponse createRoomType(RoomTypeCreateRequest request);

    RoomTypeResponse updateRoomType(String id, RoomTypeUpdateRequest request);

    RoomTypeResponse getRoomTypeById(String id);

    RoomTypeResponse getRoomTypeByCode(String code);

    List<RoomTypeResponse> getActiveRoomTypes(String roomCategoryId);

    PageResponse<RoomTypeResponse> getAllRoomTypes(Pageable pageable);

    /**
     * Lọc danh mục loại phòng theo hạng phòng, sức chứa và khoảng giá
     */
    List<RoomTypeResponse> filterRoomTypes(String roomCategoryId, int adults, int children, BigDecimal minPrice, BigDecimal maxPrice);

    void deleteRoomType(String id);
}