package com.hotelhub.property.service;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.housekeeping.repository.HousekeepingTaskRepository;
import com.hotelhub.housekeeping.service.HousekeepingServiceImpl;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.request.RoomStatusUpdateRequest;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.response.FloorPlanResponse;
import com.hotelhub.property.dto.response.PublicRoomShowcaseResponse;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.dto.response.RoomSummaryResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RoomServiceImpl implements RoomService {

    private final RoomRepository roomRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final PropertyMapper propertyMapper;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final ResortZoneService zoneService;
    private final BookingItemRepository bookingItems;

    // =========================================================================
    // 1. TẠO MỚI PHÒNG
    // =========================================================================

    @Override
    @Transactional
    public RoomResponse createRoom(RoomRequest request) {
        log.info("[RoomService] Bắt đầu tạo mới phòng: {}", request.roomNumber());

        if (roomRepository.existsByRoomNumberIgnoreCaseAndDeletedFalse(request.roomNumber())) {
            throw new BusinessException(PropertyErrorCode.ROOM_NUMBER_ALREADY_EXISTS);
        }

        RoomType roomType = findActiveRoomType(request.roomTypeId());

        Room room = propertyMapper.toEntity(request);
        room.setRoomType(roomType);
        room.setResortZone(resolveZone(request, null));
        room.setStatus(RoomStatus.VACANT_CLEAN); // Khởi tạo an toàn: phòng trống sạch

        return saveRoom(room);
    }

    // =========================================================================
    // 2. CẬP NHẬT THÔNG TIN PHÒNG
    // =========================================================================

    @Override
    @Transactional
    public RoomResponse updateRoom(String id, RoomRequest request) {
        log.info("[RoomService] Cập nhật thông tin phòng ID: {}", id);

        Room room = lockRoom(id);

        // 1. Kiểm tra trùng số phòng (khi có đổi số phòng)
        if (!room.getRoomNumber().equalsIgnoreCase(request.roomNumber())
                && roomRepository.existsByRoomNumberIgnoreCaseAndRoomIdNotAndDeletedFalse(request.roomNumber(), id)) {
            throw new BusinessException(PropertyErrorCode.ROOM_NUMBER_ALREADY_EXISTS);
        }

        boolean changingType = !room.getRoomType().getRoomTypeId().equals(request.roomTypeId());
        boolean disabling = room.isActive() && Boolean.FALSE.equals(request.active());
        if (changingType && room.getStatus() == RoomStatus.OCCUPIED) {
            throw new BusinessException(PropertyErrorCode.CANNOT_CHANGE_ROOM_TYPE_WHEN_OCCUPIED);
        }
        if (disabling && (room.getStatus() == RoomStatus.OCCUPIED || hasActiveHousekeeping(id))) {
            throw new BusinessException(PropertyErrorCode.CANNOT_DEACTIVATE_ROOM);
        }
        if ((changingType || disabling) && hasReservation(id)) {
            throw new BusinessException(PropertyErrorCode.ROOM_RESERVED);
        }
        if (changingType || (!room.isActive() && Boolean.TRUE.equals(request.active()))) {
            room.setRoomType(findActiveRoomType(request.roomTypeId()));
        }

        room.setResortZone(resolveZone(request, room.getResortZone()));
        // Khi sửa các trường khác, không làm mất lý do bảo trì đang có.
        String note = request.note();
        if (room.getStatus() == RoomStatus.MAINTENANCE) {
            if (note == null) note = room.getNote();
            if (note == null || note.isBlank()) {
                throw new BusinessException(PropertyErrorCode.MAINTENANCE_NOTE_REQUIRED);
            }
        }
        room.setNote(note);
        propertyMapper.updateEntityFromRequest(request, room);
        return saveRoom(room);
    }

    private RoomResponse saveRoom(Room room) {
        try {
            Room saved = roomRepository.save(room);
            roomRepository.flush();
            return propertyMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violation
                    && "uq_rooms_number_ci".equals(violation.getConstraintName())) {
                throw new BusinessException(PropertyErrorCode.ROOM_NUMBER_ALREADY_EXISTS, ex);
            }
            throw ex;
        }
    }

    // =========================================================================
    // 3. CẬP NHẬT TRẠNG THÁI VẬN HÀNH (BUỒNG PHÒNG & BẢO TRÌ)
    // =========================================================================

    @Override
    @Transactional
    public RoomResponse updateRoomStatus(String id, RoomStatusUpdateRequest request) {
        log.info("[RoomService] Cập nhật trạng thái phòng ID: {} sang {}", id, request.status());

        Room room = lockRoom(id);

        if (request.status() == RoomStatus.CLEANING
                || (room.getStatus() == RoomStatus.CLEANING && request.status() != RoomStatus.MAINTENANCE)
                || (request.status() == RoomStatus.VACANT_CLEAN && hasActiveHousekeeping(id))) {
            throw new BusinessException(PropertyErrorCode.INVALID_ROOM_STATUS_TRANSITION);
        }

        // RULE 1: Cấm gán thủ công sang OCCUPIED (Mã lỗi 2012)
        if (request.status() == RoomStatus.OCCUPIED) {
            throw new BusinessException(PropertyErrorCode.CANNOT_MANUALLY_OCCUPY_ROOM);
        }

        // RULE 2: Phòng đang có khách thì không cho đổi trạng thái thủ công
        // (Nếu có sự cố khẩn cấp, Lễ tân phải thực hiện Đổi phòng - Room Move qua Booking trước)
        if (room.getStatus() == RoomStatus.OCCUPIED) {
            log.warn("[RoomService] Không thể can thiệp trạng thái phòng đang có khách: {}", room.getRoomNumber());
            throw new BusinessException(PropertyErrorCode.INVALID_ROOM_STATUS_TRANSITION);
        }

        // RULE 3: Đưa vào bảo trì bắt buộc phải nhập nguyên nhân (Mã lỗi 2010)
        if (request.status() == RoomStatus.MAINTENANCE && (request.note() == null || request.note().isBlank())) {
            throw new BusinessException(PropertyErrorCode.MAINTENANCE_NOTE_REQUIRED);
        }

        room.setStatus(request.status());
        if (request.note() != null) {
            room.setNote(request.note());
        }

        Room updatedRoom = roomRepository.save(room);
        log.info("[RoomService] Phòng {} đã đổi trạng thái thành: {}", updatedRoom.getRoomNumber(), updatedRoom.getStatus());

        return propertyMapper.toResponse(updatedRoom);
    }

    // =========================================================================
    // 4. TRUY VẤN VÀ TÌM KIẾM (TỐI ƯU 1 CÂU SQL)
    // =========================================================================

    @Override
    public RoomResponse getRoomById(String id) {
        // Sử dụng findByIdAndDeletedFalse có @EntityGraph -> Tối ưu 1 câu SQL duy nhất
        Room room = roomRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));
        return propertyMapper.toResponse(room);
    }

    @Override
    public RoomResponse getRoomByNumber(String roomNumber) {
        Room room = roomRepository.findByRoomNumberIgnoreCaseAndDeletedFalse(roomNumber.trim())
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));
        return propertyMapper.toResponse(room);
    }

    @Override
    public PageResponse<RoomResponse> searchRooms(RoomStatus status, Integer floor, String roomTypeId, String zoneId, Pageable pageable) {
        Page<Room> page = roomRepository.searchRooms(status, floor, roomTypeId, zoneId, pageable);
        return PageResponse.from(page.map(propertyMapper::toResponse));
    }

    @Override
    public List<RoomResponse> getAvailableRoomsByRoomType(String roomTypeId) {
        List<Room> availableRooms = roomRepository.findByRoomTypeIdAndStatusAndActiveTrueAndDeletedFalse(
                roomTypeId, RoomStatus.VACANT_CLEAN);
        return propertyMapper.toRoomResponseList(availableRooms);
    }

    // =========================================================================
    // 5. XÓA MỀM PHÒNG
    // =========================================================================

    @Override
    @Transactional
    public void deleteRoom(String id) {
        log.info("[RoomService] Yêu cầu xóa phòng ID: {}", id);

        Room room = lockRoom(id);

        if (room.getStatus() == RoomStatus.OCCUPIED || hasActiveHousekeeping(id) || hasReservation(id)) {
            throw new BusinessException(PropertyErrorCode.CANNOT_DELETE_ACTIVE_ROOM);
        }

        room.setDeleted(true);
        room.setActive(false);
        roomRepository.save(room);

        log.info("[RoomService] Đã xóa mềm phòng: {}", room.getRoomNumber());
    }

    @Override
    public List<FloorPlanResponse> getFloorPlan(RoomStatus status, String roomTypeId, Integer floor) {
        log.info("[RoomService] Lấy sơ đồ phòng theo tầng: status={}, roomTypeId={}, floor={}", status, roomTypeId, floor);

        // 1. Lấy danh sách các phòng thỏa mãn điều kiện từ Database
        List<Room> rooms = roomRepository.findRoomsForFloorPlan(status, floor, roomTypeId);

        Map<Integer, List<Room>> roomsByFloor = new TreeMap<>(Comparator.nullsLast(Comparator.naturalOrder()));
        for (Room room : rooms) {
            roomsByFloor.computeIfAbsent(room.getFloor(), ignored -> new ArrayList<>()).add(room);
        }

        // 3. Chuyển đổi từng tầng thành FloorPlanResponse
        return roomsByFloor.entrySet().stream()
                .map(entry -> {
                    Integer floorNumber = entry.getKey();
                    List<Room> roomList = entry.getValue();

                    return new FloorPlanResponse(
                            floorNumber,
                            roomList.size(),                                     // Tổng số phòng của tầng
                            propertyMapper.toRoomResponseList(roomList)          // Danh sách chi tiết phòng
                    );
                })
                .toList();
    }

    @Override
    public RoomSummaryResponse getRoomSummary() {
        log.info("[RoomService] Bắt đầu tổng hợp thống kê trạng thái phòng");

        // 1. Lấy kết quả đếm từ DB: mỗi dòng là một cặp [RoomStatus, Count]
        List<Object[]> results = roomRepository.countRoomsGroupedByStatus();

        long vacantClean = 0;
        long occupied = 0;
        long vacantDirty = 0;
        long maintenance = 0;

        // 2. Duyệt qua kết quả để bóc tách số lượng từng trạng thái
        for (Object[] row : results) {
            RoomStatus status = (RoomStatus) row[0];
            long count = ((Number) row[1]).longValue();

            switch (status) {
                case VACANT_CLEAN -> vacantClean = count;
                case OCCUPIED -> occupied = count;
                case VACANT_DIRTY, CLEANING -> vacantDirty += count;
                case MAINTENANCE -> maintenance = count;
            }
        }

        // 3. Tính tổng số phòng
        long totalRooms = vacantClean + occupied + vacantDirty + maintenance;

        // 4. Tính tỷ lệ lấp đầy phòng (Occupancy Rate = (occupied / totalRooms) * 100)
        double occupancyRate = 0.0;
        if (totalRooms > 0) {
            occupancyRate = 100.0 * occupied / totalRooms;
        }

        log.info("[RoomService] Thống kê thành công: Total={}, Occupied={}, Clean={}, Dirty={}, Maint={}, OccupancyRate={}%",
                totalRooms, occupied, vacantClean, vacantDirty, maintenance, occupancyRate);

        // 5. Trả về DTO hoàn chỉnh
        return new RoomSummaryResponse(
                totalRooms,
                vacantClean,
                occupied,
                vacantDirty,
                maintenance,
                occupancyRate
        );
    }

    @Override
    public List<PublicRoomShowcaseResponse> getPublicRoomShowcaseByRoomType(String roomTypeId, RoomViewType viewType) {
        findActiveRoomType(roomTypeId);
        List<Room> rooms = roomRepository.findPublicShowcaseRoomsByRoomType(roomTypeId);
        return rooms.stream()
                .map(room -> {
                    RoomViewType effectiveView = propertyMapper.resolveEffectiveView(room);
                    String effectiveCover = propertyMapper.resolveEffectiveCoverImage(room);
                    List<String> effectiveGallery = propertyMapper.resolveEffectiveGalleryImages(room);
                    boolean hasCustomImages = (room.getCoverImageUrl() != null && !room.getCoverImageUrl().isBlank())
                            || (room.getGalleryImages() != null && !room.getGalleryImages().isEmpty());
                    return new PublicRoomShowcaseResponse(
                            room.getId(),
                            room.getId(),
                            room.getRoomNumber(),
                            room.getFloor(),
                            effectiveView,
                            effectiveCover,
                            effectiveGallery,
                            hasCustomImages
                    );
                })
                .filter(dto -> viewType == null || dto.viewType() == viewType)
                .toList();
    }

    private boolean hasReservation(String id) {
        return bookingItems.hasRoomAssignment(id, BookingStatus.HOLD_STATUSES);
    }

    private ResortZone resolveZone(RoomRequest request, ResortZone currentZone) {
        ResortZone zone = currentZone;
        if (request.zoneId() != null) {
            zone = zoneService.getZone(request.zoneId());
        } else if (zone == null) {
            zone = zoneService.getZone(ResortZone.MAIN_BUILDING_ID);
        }
        if (zone.getKind() == ResortZone.Kind.BUILDING && request.floor() == null) {
            throw new BusinessException(PropertyErrorCode.FLOOR_REQUIRED_FOR_BUILDING);
        }
        return zone;
    }

    private Room lockRoom(String id) {
        return roomRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));
    }

    private boolean hasActiveHousekeeping(String roomId) {
        return housekeepingTaskRepository.existsByRoomIdAndTaskStatusInAndDeletedFalse(
                roomId, HousekeepingServiceImpl.ACTIVE_STATUSES);
    }

    private RoomType findActiveRoomType(String roomTypeId) {
        RoomType type = roomTypeRepository.findById(roomTypeId)
                .filter(rt -> !rt.isDeleted())
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
        if (!type.isActive()) {
            throw new BusinessException(PropertyErrorCode.ROOM_TYPE_INACTIVE);
        }
        return type;
    }
}
