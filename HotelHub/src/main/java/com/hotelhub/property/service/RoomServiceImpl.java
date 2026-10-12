package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.dto.request.RoomStatusUpdateRequest;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RoomServiceImpl implements RoomService {

    private final RoomRepository roomRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final PropertyMapper propertyMapper;

    // =========================================================================
    // 1. TẠO MỚI PHÒNG
    // =========================================================================

    @Override
    @Transactional
    public RoomResponse createRoom(RoomRequest request) {
        log.info("[RoomService] Bắt đầu tạo mới phòng: {}", request.roomNumber());

        if (roomRepository.existsByRoomNumberAndDeletedFalse(request.roomNumber())) {
            throw new BusinessException(PropertyErrorCode.ROOM_NUMBER_ALREADY_EXISTS);
        }

        RoomType roomType = findActiveRoomType(request.roomTypeId());

        Room room = propertyMapper.toEntity(request);
        room.setRoomType(roomType);
        room.setStatus(RoomStatus.VACANT_CLEAN); // Khởi tạo an toàn: phòng trống sạch

        Room savedRoom = roomRepository.save(room);
        log.info("[RoomService] Tạo thành công phòng: {}, ID: {}", savedRoom.getRoomNumber(), savedRoom.getId());

        return propertyMapper.toResponse(savedRoom);
    }

    // =========================================================================
    // 2. CẬP NHẬT THÔNG TIN PHÒNG
    // =========================================================================

    @Override
    @Transactional
    public RoomResponse updateRoom(String id, RoomRequest request) {
        log.info("[RoomService] Cập nhật thông tin phòng ID: {}", id);

        Room room = findEntityById(id);

        // 1. Kiểm tra trùng số phòng (khi có đổi số phòng)
        if (!room.getRoomNumber().equalsIgnoreCase(request.roomNumber())
                && roomRepository.existsByRoomNumberAndIdNotAndDeletedFalse(request.roomNumber(), id)) {
            throw new BusinessException(PropertyErrorCode.ROOM_NUMBER_ALREADY_EXISTS);
        }

        // 2. Chặn đổi loại phòng khi đang có khách (Dùng mã lỗi 2011 riêng biệt)
        if (!room.getRoomType().getRoomTypeId().equals(request.roomTypeId())) {
            if (room.getStatus() == RoomStatus.OCCUPIED) {
                log.warn("[RoomService] Cố tình đổi loại phòng khi phòng {} đang có khách!", room.getRoomNumber());
                throw new BusinessException(PropertyErrorCode.CANNOT_CHANGE_ROOM_TYPE_WHEN_OCCUPIED);
            }
            RoomType newRoomType = findActiveRoomType(request.roomTypeId());
            room.setRoomType(newRoomType);
        }

        propertyMapper.updateEntityFromRequest(request, room);
        Room updatedRoom = roomRepository.save(room);

        log.info("[RoomService] Cập nhật thành công phòng: {}", updatedRoom.getRoomNumber());
        return propertyMapper.toResponse(updatedRoom);
    }

    // =========================================================================
    // 3. CẬP NHẬT TRẠNG THÁI VẬN HÀNH (BUỒNG PHÒNG & BẢO TRÌ)
    // =========================================================================

    @Override
    @Transactional
    public RoomResponse updateRoomStatus(String id, RoomStatusUpdateRequest request) {
        log.info("[RoomService] Cập nhật trạng thái phòng ID: {} sang {}", id, request.status());

        Room room = findEntityById(id);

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
        Room room = roomRepository.findByRoomNumberAndDeletedFalse(roomNumber)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));
        return propertyMapper.toResponse(room);
    }

    @Override
    public PageResponse<RoomResponse> searchRooms(RoomStatus status, Integer floor, String roomTypeId, Pageable pageable) {
        Page<Room> page = roomRepository.searchRooms(status, floor, roomTypeId, pageable);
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

        Room room = findEntityById(id);

        if (room.getStatus() == RoomStatus.OCCUPIED) {
            log.warn("[RoomService] Không thể xóa phòng {} đang có khách!", room.getRoomNumber());
            throw new BusinessException(PropertyErrorCode.CANNOT_DELETE_ACTIVE_ROOM);
        }

        room.setDeleted(true);
        room.setActive(false);
        roomRepository.save(room);

        log.info("[RoomService] Đã xóa mềm phòng: {}", room.getRoomNumber());
    }

    // =========================================================================
    // HELPER METHODS NỘI BỘ
    // =========================================================================

    private Room findEntityById(String id) {
        return roomRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));
    }

    private RoomType findActiveRoomType(String roomTypeId) {
        return roomTypeRepository.findById(roomTypeId)
                .filter(rt -> !rt.isDeleted())
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
    }
}