package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.dto.request.roomtype.RoomTypeCreateRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeUpdateRequest;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RoomTypeServiceImpl implements RoomTypeService {

    private final RoomTypeRepository roomTypeRepository;
    private final RoomRepository roomRepository;
    private final PropertyMapper propertyMapper;

    // =========================================================================
    // WRITE OPERATIONS (CÓ THAY ĐỔI DỮ LIỆU)
    // =========================================================================

    @Override
    @Transactional
    @CacheEvict(value = "room_types", allEntries = true)
    public RoomTypeResponse createRoomType(RoomTypeCreateRequest request) {
        log.info("[RoomTypeService] Tạo mới loại phòng với mã: {}", request.code());

        if (roomTypeRepository.existsByCodeAndDeletedFalse(request.code())) {
            throw new BusinessException(PropertyErrorCode.ROOM_TYPE_CODE_ALREADY_EXISTS);
        }

        RoomType roomType = propertyMapper.toEntity(request);
        RoomType savedRoomType = roomTypeRepository.save(roomType);

        log.info("[RoomTypeService] Đã tạo thành công loại phòng: id={}, code={}", savedRoomType.getId(), savedRoomType.getCode());
        return propertyMapper.toResponse(savedRoomType);
    }

    @Override
    @Transactional
    @CacheEvict(value = "room_types", allEntries = true)
    public RoomTypeResponse updateRoomType(UUID id, RoomTypeUpdateRequest request) {
        log.info("[RoomTypeService] Cập nhật loại phòng: id={}", id);

        RoomType roomType = findEntityById(id);

        propertyMapper.updateEntityFromRequest(request, roomType);
        RoomType updatedRoomType = roomTypeRepository.save(roomType);

        log.info("[RoomTypeService] Đã cập nhật thành công loại phòng: id={}", id);
        return propertyMapper.toResponse(updatedRoomType);
    }

    @Override
    @Transactional
    @CacheEvict(value = "room_types", allEntries = true)
    public void deleteRoomType(UUID id) {
        log.info("[RoomTypeService] Yêu cầu xóa loại phòng: id={}", id);

        RoomType roomType = findEntityById(id);

        // BẢO VỆ RÀNG BUỘC NGHIỆP VỤ: Dùng đúng mã lỗi 2009 rõ nghĩa
        long roomsCount = roomRepository.countByRoomTypeIdAndDeletedFalse(id);
        if (roomsCount > 0) {
            log.warn("[RoomTypeService] Không thể xóa loại phòng id={} vì vẫn còn {} phòng trực thuộc", id, roomsCount);
            throw new BusinessException(PropertyErrorCode.CANNOT_DELETE_ROOM_TYPE_IN_USE);
        }

        roomType.setDeleted(true);
        roomType.setActive(false);
        roomTypeRepository.save(roomType);

        log.info("[RoomTypeService] Đã xóa mềm thành công loại phòng: id={}", id);
    }

    // =========================================================================
    // READ OPERATIONS (CACHE REDIS CÓ PREFIX RÕ RÀNG)
    // =========================================================================

    @Override
    @Cacheable(value = "room_types", key = "'id:' + #id")
    public RoomTypeResponse getRoomTypeById(UUID id) {
        log.debug("[RoomTypeService] Cache miss - Lấy loại phòng theo id={}", id);
        RoomType roomType = roomTypeRepository.findByIdWithAmenities(id)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
        return propertyMapper.toResponse(roomType);
    }

    @Override
    @Cacheable(value = "room_types", key = "'code:' + #code")
    public RoomTypeResponse getRoomTypeByCode(String code) {
        log.debug("[RoomTypeService] Cache miss - Lấy loại phòng theo code={}", code);
        RoomType roomType = roomTypeRepository.findByCodeWithAmenities(code)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
        return propertyMapper.toResponse(roomType);
    }

    @Override
    @Cacheable(value = "room_types", key = "'all_active'")
    public List<RoomTypeResponse> getActiveRoomTypes() {
        log.debug("[RoomTypeService] Cache miss - Lấy toàn bộ danh sách loại phòng active");
        return propertyMapper.toRoomTypeResponseList(roomTypeRepository.findAllByActiveTrueAndDeletedFalse());
    }

    @Override
    @Cacheable(value = "room_types", key = "'all'")
    public PageResponse<RoomTypeResponse> getAllRoomTypes(Pageable pageable) {
        Page<RoomType> page = roomTypeRepository.findAllByDeletedFalse(pageable);
        return PageResponse.from(page.map(propertyMapper::toResponse));
    }

    @Override
    public List<RoomTypeResponse> filterRoomTypes(int adults, int children, BigDecimal minPrice, BigDecimal maxPrice) {
        log.debug("[RoomTypeService] Lọc loại phòng: adults={}, children={}, minPrice={}, maxPrice={}",
                adults, children, minPrice, maxPrice);
        List<RoomType> matchingRoomTypes = roomTypeRepository.findAvailableRoomTypes(adults, children, minPrice, maxPrice);
        return propertyMapper.toRoomTypeResponseList(matchingRoomTypes);
    }

    // =========================================================================
    // HELPER METHOD
    // =========================================================================

    private RoomType findEntityById(UUID id) {
        return roomTypeRepository.findById(id)
                .filter(rt -> !rt.isDeleted())
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
    }
}