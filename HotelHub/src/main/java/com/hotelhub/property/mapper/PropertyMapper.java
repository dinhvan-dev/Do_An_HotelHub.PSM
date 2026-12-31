package com.hotelhub.property.mapper;

import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeCreateRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeUpdateRequest;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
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
    @Mapping(target = "lodgingKind", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "bedroomCount", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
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
     * Bỏ qua 'roomType', 'status' và 'galleryImages' để xử lý an toàn trong Service / @AfterMapping
     */
    @Mapping(target = "roomType", ignore = true)
    @Mapping(target = "resortZone", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "roomId", ignore = true)
    @Mapping(target = "galleryImages", ignore = true)
    @Mapping(target = "active", defaultValue = "true")
    Room toEntity(RoomRequest request);

    @Mapping(target = "roomType", ignore = true)
    @Mapping(target = "resortZone", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "roomId", ignore = true)
    @Mapping(target = "galleryImages", ignore = true)
    @Mapping(target = "active", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "note", ignore = true)
    void updateEntityFromRequest(RoomRequest request, @MappingTarget Room room);

    @AfterMapping
    default void applyRoomImages(RoomRequest request, @MappingTarget Room room) {
        if (room.getGalleryImages() == null) {
            room.setGalleryImages(new ArrayList<>());
        }
        if (request.galleryImages() != null) {
            room.getGalleryImages().clear();
            room.getGalleryImages().addAll(request.galleryImages());
        }
    }

    /**
     * Ánh xạ phẳng từ Room sang Flat DTO RoomResponse kèm hướng nhìn & ảnh riêng / ảnh kế thừa hiệu lực
     */
    @Mapping(source = "roomId", target = "roomId")
    @Mapping(source = "roomId", target = "id")
    @Mapping(source = "viewType", target = "viewType")
    @Mapping(source = "roomType.viewType", target = "roomTypeViewType")
    @Mapping(target = "effectiveViewType", expression = "java(resolveEffectiveView(room))")
    @Mapping(target = "galleryImages", expression = "java(copyImageList(room.getGalleryImages()))")
    @Mapping(source = "roomType.coverImageUrl", target = "roomTypeCoverImageUrl")
    @Mapping(target = "effectiveCoverImageUrl", expression = "java(resolveEffectiveCoverImage(room))")
    @Mapping(target = "effectiveGalleryImages", expression = "java(resolveEffectiveGalleryImages(room))")
    @Mapping(source = "roomType.roomTypeId", target = "roomTypeId")
    @Mapping(source = "roomType.name", target = "roomTypeName")
    @Mapping(source = "roomType.code", target = "roomTypeCode")
    @Mapping(source = "roomType.roomCategory.categoryId", target = "roomCategoryId")
    @Mapping(source = "roomType.roomCategory.name", target = "roomCategoryName")
    @Mapping(source = "roomType.basePrice", target = "basePrice")
    @Mapping(source = "resortZone.id", target = "zoneId")
    @Mapping(source = "resortZone.name", target = "zoneName")
    @Mapping(source = "roomType.lodgingKind", target = "lodgingKind")
    @Mapping(source = "roomType.bedroomCount", target = "bedroomCount")
    RoomResponse toResponse(Room room);

    List<RoomResponse> toRoomResponseList(List<Room> rooms);

    default RoomViewType resolveEffectiveView(Room room) {
        if (room == null) {
            return null;
        }
        if (room.getViewType() != null) {
            return room.getViewType();
        }
        return room.getRoomType() != null ? room.getRoomType().getViewType() : null;
    }

    default List<String> copyImageList(List<String> images) {
        if (images == null || images.isEmpty()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(images);
    }

    default String resolveEffectiveCoverImage(Room room) {
        if (room == null) {
            return null;
        }
        if (room.getCoverImageUrl() != null && !room.getCoverImageUrl().isBlank()) {
            return room.getCoverImageUrl();
        }
        if (room.getGalleryImages() != null) {
            for (String img : room.getGalleryImages()) {
                if (img != null && !img.isBlank()) {
                    return img;
                }
            }
        }
        RoomType roomType = room.getRoomType();
        if (roomType != null) {
            if (roomType.getCoverImageUrl() != null && !roomType.getCoverImageUrl().isBlank()) {
                return roomType.getCoverImageUrl();
            }
            if (roomType.getGalleryImages() != null) {
                for (String img : roomType.getGalleryImages()) {
                    if (img != null && !img.isBlank()) {
                        return img;
                    }
                }
            }
        }
        return null;
    }

    default List<String> resolveEffectiveGalleryImages(Room room) {
        if (room == null) {
            return new ArrayList<>();
        }
        LinkedHashSet<String> ownImages = new LinkedHashSet<>();
        if (room.getCoverImageUrl() != null && !room.getCoverImageUrl().isBlank()) {
            ownImages.add(room.getCoverImageUrl().trim());
        }
        if (room.getGalleryImages() != null) {
            for (String img : room.getGalleryImages()) {
                if (img != null && !img.isBlank()) {
                    ownImages.add(img.trim());
                }
            }
        }
        if (!ownImages.isEmpty()) {
            return new ArrayList<>(ownImages);
        }

        LinkedHashSet<String> fallbackImages = new LinkedHashSet<>();
        RoomType roomType = room.getRoomType();
        if (roomType != null) {
            if (roomType.getCoverImageUrl() != null && !roomType.getCoverImageUrl().isBlank()) {
                fallbackImages.add(roomType.getCoverImageUrl().trim());
            }
            if (roomType.getGalleryImages() != null) {
                for (String img : roomType.getGalleryImages()) {
                    if (img != null && !img.isBlank()) {
                        fallbackImages.add(img.trim());
                    }
                }
            }
        }
        return new ArrayList<>(fallbackImages);
    }
}
