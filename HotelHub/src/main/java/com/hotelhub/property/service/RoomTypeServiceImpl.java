package com.hotelhub.property.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.RoomCategory;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.dto.request.roomtype.RoomTypeCreateRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeUpdateRequest;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomCategoryRepository;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RoomTypeServiceImpl implements RoomTypeService {

    private final RoomTypeRepository roomTypeRepository;
    private final RoomCategoryRepository roomCategoryRepository;
    private final RoomRepository roomRepository;
    private final PropertyMapper propertyMapper;

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "room_types", allEntries = true),
            @CacheEvict(value = "room_categories", allEntries = true)
    })
    public RoomTypeResponse createRoomType(RoomTypeCreateRequest request) {
        log.info("[RoomTypeService] Tạo mới loại phòng với mã: {}", request.code());

        if (roomTypeRepository.existsByCodeAndDeletedFalse(request.code())) {
            throw new BusinessException(PropertyErrorCode.ROOM_TYPE_CODE_ALREADY_EXISTS);
        }

        RoomCategory category = findCategoryById(request.roomCategoryId());

        RoomType roomType = propertyMapper.toEntity(request);
        roomType.setRoomCategory(category);
        try {
            RoomType savedRoomType = roomTypeRepository.save(roomType);
            roomTypeRepository.flush();

            log.info("[RoomTypeService] Đã tạo thành công loại phòng: id={}, code={}", savedRoomType.getId(), savedRoomType.getCode());
            return propertyMapper.toResponse(savedRoomType);
        } catch (DataIntegrityViolationException ex) {
            log.warn("[RoomTypeService] Xung đột trùng mã loại phòng {}: {}", request.code(), ex.getMessage());
            throw new BusinessException(PropertyErrorCode.ROOM_TYPE_CODE_ALREADY_EXISTS);
        }
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "room_types", allEntries = true),
            @CacheEvict(value = "room_categories", allEntries = true)
    })
    public RoomTypeResponse updateRoomType(String id, RoomTypeUpdateRequest request) {
        log.info("[RoomTypeService] Cập nhật loại phòng: id={}", id);

        RoomType roomType = findEntityById(id);

        if (request.roomCategoryId() != null && !request.roomCategoryId().isBlank()) {
            RoomCategory category = findCategoryById(request.roomCategoryId());
            roomType.setRoomCategory(category);
        }

        propertyMapper.updateEntityFromRequest(request, roomType);
        RoomType updatedRoomType = roomTypeRepository.save(roomType);

        log.info("[RoomTypeService] Đã cập nhật thành công loại phòng: id={}", id);
        return propertyMapper.toResponse(updatedRoomType);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "room_types", allEntries = true),
            @CacheEvict(value = "room_categories", allEntries = true)
    })
    public void deleteRoomType(String id) {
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
    public RoomTypeResponse getRoomTypeById(String id) {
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
    @Cacheable(value = "room_types", key = "'all_active:' + (#roomCategoryId != null ? #roomCategoryId : 'all')")
    public List<RoomTypeResponse> getActiveRoomTypes(String roomCategoryId) {
        log.debug("[RoomTypeService] Cache miss - Lấy danh sách loại phòng active, category={}", roomCategoryId);
        List<RoomType> list = (roomCategoryId == null || roomCategoryId.isBlank())
                ? roomTypeRepository.findAllByActiveTrueAndDeletedFalse()
                : roomTypeRepository.findActiveByCategory(roomCategoryId.trim());
        return propertyMapper.toRoomTypeResponseList(list);
    }

    @Override
    @Cacheable(value = "room_types", key = "'page:' + #pageable.pageNumber + ':' + #pageable.pageSize + ':' + #pageable.sort")
    public PageResponse<RoomTypeResponse> getAllRoomTypes(Pageable pageable) {
        Page<RoomType> page = roomTypeRepository.findAllByDeletedFalse(pageable);
        return PageResponse.from(page.map(propertyMapper::toResponse));
    }

    @Override
    public List<RoomTypeResponse> filterRoomTypes(String roomCategoryId, int adults, int children, BigDecimal minPrice, BigDecimal maxPrice) {
        log.debug("[RoomTypeService] Lọc loại phòng: category={}, adults={}, children={}, minPrice={}, maxPrice={}",
                roomCategoryId, adults, children, minPrice, maxPrice);
        String cleanCategory = (roomCategoryId != null && !roomCategoryId.isBlank()) ? roomCategoryId.trim() : null;
        List<RoomType> matchingRoomTypes = roomTypeRepository.findAvailableRoomTypes(cleanCategory, adults, children, minPrice, maxPrice);
        return propertyMapper.toRoomTypeResponseList(matchingRoomTypes);
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private RoomType findEntityById(String id) {
        return roomTypeRepository.findById(id)
                .filter(rt -> !rt.isDeleted())
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
    }

    private RoomCategory findCategoryById(String categoryId) {
        return roomCategoryRepository.findByIdAndDeletedFalse(categoryId)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_CATEGORY_NOT_FOUND));
    }
}