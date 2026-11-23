package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryCreateRequest;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryUpdateRequest;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface RoomCategoryService {

    RoomCategoryResponse createRoomCategory(RoomCategoryCreateRequest request);

    RoomCategoryResponse updateRoomCategory(String id, RoomCategoryUpdateRequest request);

    RoomCategoryResponse getRoomCategoryById(String id);

    List<RoomCategoryResponse> getActiveRoomCategories();

    PageResponse<RoomCategoryResponse> getAllRoomCategories(Pageable pageable);

    void deleteRoomCategory(String id);
}
