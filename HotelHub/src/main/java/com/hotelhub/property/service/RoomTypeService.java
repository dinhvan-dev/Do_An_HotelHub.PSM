package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.dto.request.roomtype.RoomTypeCreateRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeUpdateRequest;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface RoomTypeService {

    RoomTypeResponse createRoomType(RoomTypeCreateRequest request);

    RoomTypeResponse updateRoomType(UUID id, RoomTypeUpdateRequest request);

    RoomTypeResponse getRoomTypeById(UUID id);

    RoomTypeResponse getRoomTypeByCode(String code);

    List<RoomTypeResponse> getActiveRoomTypes();

    PageResponse<RoomTypeResponse> getAllRoomTypes(Pageable pageable);

    /**
     * Lọc danh mục loại phòng theo tiêu chí sức chứa và khoảng giá
     * (Chuẩn hóa tên hàm phản ánh đúng bản chất Catalog Filter)
     */
    List<RoomTypeResponse> filterRoomTypes(int adults, int children, BigDecimal minPrice, BigDecimal maxPrice);

    void deleteRoomType(UUID id);
}