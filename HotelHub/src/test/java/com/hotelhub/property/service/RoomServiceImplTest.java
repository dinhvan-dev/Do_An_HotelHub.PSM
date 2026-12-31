package com.hotelhub.property.service;

import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RoomServiceImplTest {

    private final RoomRepository roomRepository = mock(RoomRepository.class);
    private final RoomTypeRepository roomTypeRepository = mock(RoomTypeRepository.class);
    private final PropertyMapper propertyMapper = Mappers.getMapper(PropertyMapper.class);
    private final ResortZoneService zoneService = mock(ResortZoneService.class);
    private final ResortZone mainBuilding = new ResortZone();
    private final RoomServiceImpl roomService = new RoomServiceImpl(roomRepository, roomTypeRepository, propertyMapper,
            mock(com.hotelhub.housekeeping.repository.HousekeepingTaskRepository.class), zoneService,
            mock(BookingItemRepository.class));

    @BeforeEach
    void setUpMainBuilding() {
        mainBuilding.setId(ResortZone.MAIN_BUILDING_ID);
        mainBuilding.setName("Tòa chính");
        mainBuilding.setKind(ResortZone.Kind.BUILDING);
        when(zoneService.getZone(ResortZone.MAIN_BUILDING_ID)).thenReturn(mainBuilding);
    }

    @Test
    void createRoomWithoutOwnImageInheritsEffectiveImagesFromRoomType() {
        RoomType roomType = RoomType.builder()
                .roomTypeId("rt-dlx")
                .code("RT_DLX")
                .name("Deluxe Ocean View")
                .viewType(RoomViewType.OCEAN)
                .basePrice(new BigDecimal("1500000"))
                .maxOccupancy(2)
                .coverImageUrl("/hotelhub/uploads/rooms/dlx-cover.jpg")
                .galleryImages(new ArrayList<>(List.of(
                        "/hotelhub/uploads/rooms/dlx-cover.jpg",
                        "/hotelhub/uploads/rooms/dlx-balcony.jpg"
                )))
                .build();

        when(roomRepository.existsByRoomNumberIgnoreCaseAndDeletedFalse("305")).thenReturn(false);
        when(roomTypeRepository.findById("rt-dlx")).thenReturn(Optional.of(roomType));
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> {
            Room r = inv.getArgument(0);
            r.setId("room-305");
            return r;
        });

        RoomRequest request = new RoomRequest("305", 3, "rt-dlx", "Hướng biển", true, null, null);
        RoomResponse response = roomService.createRoom(request);

        assertEquals("room-305", response.id());
        assertEquals(ResortZone.MAIN_BUILDING_ID, response.zoneId());
        assertNull(response.viewType());
        assertEquals(RoomViewType.OCEAN, response.roomTypeViewType());
        assertEquals(RoomViewType.OCEAN, response.effectiveViewType());
        assertNull(response.coverImageUrl());
        assertTrue(response.galleryImages().isEmpty());
        assertEquals("/hotelhub/uploads/rooms/dlx-cover.jpg", response.roomTypeCoverImageUrl());
        assertEquals("/hotelhub/uploads/rooms/dlx-cover.jpg", response.effectiveCoverImageUrl());
        assertEquals(
                List.of("/hotelhub/uploads/rooms/dlx-cover.jpg", "/hotelhub/uploads/rooms/dlx-balcony.jpg"),
                response.effectiveGalleryImages()
        );
    }

    @Test
    void updateRoomSetsCustomImagesAndRevertsToRoomTypeWhenCleared() {
        RoomType roomType = RoomType.builder()
                .roomTypeId("rt-std")
                .code("RT_STD")
                .name("Standard Room")
                .basePrice(new BigDecimal("500000"))
                .maxOccupancy(2)
                .coverImageUrl("/hotelhub/uploads/rooms/std-default.jpg")
                .galleryImages(new ArrayList<>(List.of("/hotelhub/uploads/rooms/std-default.jpg")))
                .build();

        Room existing = Room.builder()
                .roomId("room-101")
                .roomNumber("101")
                .floor(1)
                .resortZone(mainBuilding)
                .roomType(roomType)
                .status(RoomStatus.VACANT_CLEAN)
                .active(true)
                .galleryImages(new ArrayList<>())
                .build();

        when(roomRepository.findByIdForUpdate("room-101")).thenReturn(Optional.of(existing));
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Đặt ảnh riêng, hướng nhìn riêng và gallery riêng cho phòng 101
        RoomRequest customRequest = new RoomRequest(
                "101", 1, "rt-std", RoomViewType.POOL, "Phòng góc mới sơn", true,
                "/hotelhub/uploads/rooms/101-cover.jpg",
                List.of("/hotelhub/uploads/rooms/101-bath.jpg", "/hotelhub/uploads/rooms/101-view.jpg")
        );
        RoomResponse updated = roomService.updateRoom("room-101", customRequest);

        assertEquals(RoomViewType.POOL, updated.viewType());
        assertEquals(RoomViewType.POOL, updated.effectiveViewType());
        assertEquals("/hotelhub/uploads/rooms/101-cover.jpg", updated.coverImageUrl());
        assertEquals("/hotelhub/uploads/rooms/101-cover.jpg", updated.effectiveCoverImageUrl());
        assertEquals(
                List.of(
                        "/hotelhub/uploads/rooms/101-cover.jpg",
                        "/hotelhub/uploads/rooms/101-bath.jpg",
                        "/hotelhub/uploads/rooms/101-view.jpg"
                ),
                updated.effectiveGalleryImages()
        );

        // 2. Xóa ảnh riêng -> tự động quay lại kế thừa ảnh của Loại phòng cha
        RoomRequest clearRequest = new RoomRequest("101", 1, "rt-std", "Phòng góc mới sơn", true, "", List.of());
        RoomResponse reverted = roomService.updateRoom("room-101", clearRequest);

        assertNull(reverted.coverImageUrl());
        assertTrue(reverted.galleryImages().isEmpty());
        assertEquals("/hotelhub/uploads/rooms/std-default.jpg", reverted.effectiveCoverImageUrl());
        assertEquals(List.of("/hotelhub/uploads/rooms/std-default.jpg"), reverted.effectiveGalleryImages());
    }

    @Test
    void standaloneZoneAcceptsAUnitWithoutFloorButBuildingRejectsIt() {
        ResortZone villaZone = new ResortZone();
        villaZone.setId("villa-zone");
        villaZone.setName("Khu Villa ven biển");
        villaZone.setKind(ResortZone.Kind.STANDALONE);
        RoomType type = RoomType.builder().roomTypeId("rt-villa").name("Villa").build();
        when(zoneService.getZone(villaZone.getId())).thenReturn(villaZone);
        when(roomTypeRepository.findById(type.getId())).thenReturn(Optional.of(type));
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> inv.getArgument(0));

        var standaloneRequest = new RoomRequest("V-01", null, type.getId(), null,
                null, true, null, null, villaZone.getId());
        var unit = roomService.createRoom(standaloneRequest);
        assertNull(unit.floor());
        assertEquals(villaZone.getId(), unit.zoneId());
        assertEquals(villaZone.getName(), unit.zoneName());

        var buildingRequest = new RoomRequest("102", null, type.getId(), null, true);
        BusinessException failure = assertThrows(BusinessException.class, () -> roomService.createRoom(buildingRequest));
        assertEquals(PropertyErrorCode.FLOOR_REQUIRED_FOR_BUILDING, failure.getErrorCode());
    }

    @Test
    void floorPlanIncludesStandaloneUnitsAfterBuildingFloors() {
        Room villa = Room.builder().roomNumber("V-01").build();
        Room buildingRoom = Room.builder().roomNumber("101").floor(1).build();
        when(roomRepository.findRoomsForFloorPlan(null, null, null)).thenReturn(List.of(villa, buildingRoom));

        var floorPlan = roomService.getFloorPlan(null, null, null);

        assertEquals(2, floorPlan.size());
        assertEquals(1, floorPlan.get(0).floor());
        assertNull(floorPlan.get(1).floor());
        assertEquals("V-01", floorPlan.get(1).rooms().getFirst().roomNumber());
    }

    @Test
    void publicRoomShowcaseReturnsCustomRoomPhotosAndFiltersByEffectiveView() {
        RoomType deluxeType = RoomType.builder()
                .roomTypeId("rt-dlx")
                .code("RT_DLX")
                .name("Deluxe")
                .viewType(RoomViewType.CITY)
                .coverImageUrl("/hotelhub/uploads/rooms/dlx-cover.jpg")
                .galleryImages(new ArrayList<>(List.of("/hotelhub/uploads/rooms/dlx-cover.jpg")))
                .active(true)
                .build();

        Room room301Ocean = Room.builder()
                .roomId("r-301")
                .roomNumber("301")
                .floor(3)
                .roomType(deluxeType)
                .viewType(RoomViewType.OCEAN)
                .coverImageUrl("/hotelhub/uploads/rooms/301-ocean.jpg")
                .galleryImages(new ArrayList<>(List.of("/hotelhub/uploads/rooms/301-balcony.jpg")))
                .status(RoomStatus.VACANT_CLEAN)
                .active(true)
                .build();

        Room room302City = Room.builder()
                .roomId("r-302")
                .roomNumber("302")
                .floor(3)
                .roomType(deluxeType)
                .status(RoomStatus.OCCUPIED)
                .active(true)
                .galleryImages(new ArrayList<>())
                .build();

        when(roomTypeRepository.findById("rt-dlx")).thenReturn(Optional.of(deluxeType));
        when(roomRepository.findPublicShowcaseRoomsByRoomType("rt-dlx"))
                .thenReturn(List.of(room301Ocean, room302City));

        var allShowcase = roomService.getPublicRoomShowcaseByRoomType("rt-dlx", null);
        assertEquals(2, allShowcase.size());
        assertEquals("301", allShowcase.get(0).roomNumber());
        assertEquals(RoomViewType.OCEAN, allShowcase.get(0).viewType());
        assertTrue(allShowcase.get(0).hasCustomImages());
        assertEquals(
                List.of("/hotelhub/uploads/rooms/301-ocean.jpg", "/hotelhub/uploads/rooms/301-balcony.jpg"),
                allShowcase.get(0).galleryImages()
        );
        assertEquals("302", allShowcase.get(1).roomNumber());
        assertEquals(RoomViewType.CITY, allShowcase.get(1).viewType());
        assertFalse(allShowcase.get(1).hasCustomImages());
        assertEquals("/hotelhub/uploads/rooms/dlx-cover.jpg", allShowcase.get(1).coverImageUrl());

        var oceanOnly = roomService.getPublicRoomShowcaseByRoomType("rt-dlx", RoomViewType.OCEAN);
        assertEquals(1, oceanOnly.size());
        assertEquals("301", oceanOnly.get(0).roomNumber());
    }
}
