package com.hotelhub.property.mapper;

import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeCreateRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeUpdateRequest;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

import java.util.List;

@Mapper(
        componentModel = "spring",
        unmappedTargetPolicy = ReportingPolicy.IGNORE // Tự động bỏ qua các trường Auditing/ID mà không cần viết lặp đi lặp lại
)
public interface PropertyMapper {

    // =========================================================================
    // 1. ÁNH XẠ CHO ROOM TYPE (LOẠI PHÒNG)
    // =========================================================================

    @Mapping(target = "roomTypeId", ignore = true)
    @Mapping(target = "roomCategory", ignore = true)
    RoomType toEntity(RoomTypeCreateRequest request);

    /**
     * Cập nhật thông tin RoomType:
     * - Bỏ qua trường 'code' (khóa nghiệp vụ bất biến)
     * - Bỏ qua 'roomCategory', 'amenities' và 'galleryImages' để xử lý an toàn trong Service / @AfterMapping
     */
    @Mapping(target = "roomTypeId", ignore = true)
    @Mapping(target = "code", ignore = true)
    @Mapping(target = "roomCategory", ignore = true)
    @Mapping(target = "amenities", ignore = true)
    @Mapping(target = "galleryImages", ignore = true)
    void updateEntityFromRequest(RoomTypeUpdateRequest request, @MappingTarget RoomType roomType);

    /**
     * Chuẩn hóa cập nhật Collection cho Hibernate:
     * Tuyệt đối không gán mới đối tượng Collection (tránh vỡ PersistentCollection của Hibernate),
     * mà dùng clear() và addAll() trên Collection hiện tại của Entity.
     */
    @AfterMapping
    default void updateCollections(RoomTypeUpdateRequest request, @MappingTarget RoomType roomType) {
        if (request.amenities() != null) {
            roomType.getAmenities().clear();
            roomType.getAmenities().addAll(request.amenities());
        }
        if (request.galleryImages() != null) {
            roomType.getGalleryImages().clear();
            roomType.getGalleryImages().addAll(request.galleryImages());
        }
    }

    @Mapping(source = "roomTypeId", target = "roomTypeId")
    @Mapping(source = "roomTypeId", target = "id")
    @Mapping(source = "roomCategory.categoryId", target = "roomCategoryId")
    @Mapping(source = "roomCategory.code", target = "roomCategoryCode")
    @Mapping(source = "roomCategory.name", target = "roomCategoryName")
    @Mapping(source = "roomCategory.tierLevel", target = "tierLevel")
    RoomTypeResponse toResponse(RoomType roomType);

    List<RoomTypeResponse> toRoomTypeResponseList(List<RoomType> roomTypes);


    // =========================================================================
    // 2. ÁNH XẠ CHO ROOM (PHÒNG VẬT LÝ)
    // =========================================================================

    /**
     * Chuyển từ RoomRequest sang Room:
     * Bỏ qua 'roomType' và 'status' vì Service sẽ tự truy vấn và gán thực thể chuẩn xác
     */
    @Mapping(target = "roomType", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "roomId", ignore = true)
    Room toEntity(RoomRequest request);

    @Mapping(target = "roomType", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "roomId", ignore = true)
    void updateEntityFromRequest(RoomRequest request, @MappingTarget Room room);

    /**
     * Ánh xạ phẳng từ Room sang Flat DTO RoomResponse
     */
    @Mapping(source = "roomId", target = "roomId")
    @Mapping(source = "roomId", target = "id")
    @Mapping(source = "roomType.roomTypeId", target = "roomTypeId")
    @Mapping(source = "roomType.name", target = "roomTypeName")
    @Mapping(source = "roomType.code", target = "roomTypeCode")
    @Mapping(source = "roomType.basePrice", target = "basePrice")
    RoomResponse toResponse(Room room);

    List<RoomResponse> toRoomResponseList(List<Room> rooms);
}