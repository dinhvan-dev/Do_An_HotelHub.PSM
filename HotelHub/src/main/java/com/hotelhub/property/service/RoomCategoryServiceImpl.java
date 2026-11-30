package com.hotelhub.property.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.domain.RoomCategory;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryCreateRequest;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryUpdateRequest;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.repository.RoomCategoryRepository;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RoomCategoryServiceImpl implements RoomCategoryService {

    private final RoomCategoryRepository roomCategoryRepository;
    private final RoomTypeRepository roomTypeRepository;

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "room_categories", allEntries = true),
            @CacheEvict(value = "room_types", allEntries = true)
    })
    public RoomCategoryResponse createRoomCategory(RoomCategoryCreateRequest request) {
        log.info("[RoomCategoryService] Tạo mới hạng phòng với mã: {}", request.code());

        if (roomCategoryRepository.existsByCodeAndDeletedFalse(request.code())) {
            throw new BusinessException(PropertyErrorCode.ROOM_CATEGORY_CODE_ALREADY_EXISTS);
        }

        RoomCategory category = new RoomCategory();
        category.setCode(request.code());
        category.setName(request.name());
        category.setDescription(request.description());
        category.setTierLevel(request.tierLevel());
        category.setCoverImageUrl(request.coverImageUrl());
        category.setActive(Boolean.TRUE.equals(request.active()));

        try {
            RoomCategory saved = roomCategoryRepository.save(category);
            roomCategoryRepository.flush();
            return toResponse(saved, 0L);
        } catch (DataIntegrityViolationException ex) {
            log.warn("[RoomCategoryService] Xung đột trùng mã hạng phòng {}: {}", request.code(), ex.getMessage());
            throw new BusinessException(PropertyErrorCode.ROOM_CATEGORY_CODE_ALREADY_EXISTS);
        }
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "room_categories", allEntries = true),
            @CacheEvict(value = "room_types", allEntries = true)
    })
    public RoomCategoryResponse updateRoomCategory(String id, RoomCategoryUpdateRequest request) {
        log.info("[RoomCategoryService] Cập nhật hạng phòng id={}", id);

        RoomCategory category = findEntityById(id);
        category.setName(request.name());
        category.setDescription(request.description());
        category.setTierLevel(request.tierLevel());
        category.setCoverImageUrl(request.coverImageUrl());
        category.setActive(Boolean.TRUE.equals(request.active()));

        RoomCategory updated = roomCategoryRepository.save(category);
        long typeCount = roomTypeRepository.countByRoomCategoryIdAndDeletedFalse(id);
        return toResponse(updated, typeCount);
    }

    @Override
    @Cacheable(value = "room_categories", key = "'id:' + #id")
    public RoomCategoryResponse getRoomCategoryById(String id) {
        RoomCategory category = findEntityById(id);
        long typeCount = roomTypeRepository.countByRoomCategoryIdAndDeletedFalse(id);
        return toResponse(category, typeCount);
    }

    @Override
    @Cacheable(value = "room_categories", key = "'all_active'")
    public List<RoomCategoryResponse> getActiveRoomCategories() {
        List<RoomCategory> categories = roomCategoryRepository.findAllByActiveTrueAndDeletedFalseOrderByTierLevelAscNameAsc();
        Map<String, Long> countMap = loadRoomTypeCountsByCategory();
        return categories.stream()
                .map(c -> toResponse(c, countMap.getOrDefault(c.getId(), 0L)))
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }

    @Override
    public PageResponse<RoomCategoryResponse> getAllRoomCategories(Pageable pageable) {
        Page<RoomCategory> page = roomCategoryRepository.findAllByDeletedFalse(pageable);
        Map<String, Long> countMap = loadRoomTypeCountsByCategory();
        return PageResponse.from(page.map(c -> toResponse(c, countMap.getOrDefault(c.getId(), 0L))));
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "room_categories", allEntries = true),
            @CacheEvict(value = "room_types", allEntries = true)
    })
    public void deleteRoomCategory(String id) {
        log.info("[RoomCategoryService] Yêu cầu xóa hạng phòng id={}", id);

        RoomCategory category = findEntityById(id);
        long typeCount = roomTypeRepository.countByRoomCategoryIdAndDeletedFalse(id);
        if (typeCount > 0) {
            throw new BusinessException(PropertyErrorCode.CANNOT_DELETE_ROOM_CATEGORY_IN_USE);
        }

        category.setDeleted(true);
        category.setActive(false);
        roomCategoryRepository.save(category);
    }

    private RoomCategory findEntityById(String id) {
        return roomCategoryRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_CATEGORY_NOT_FOUND));
    }

    private Map<String, Long> loadRoomTypeCountsByCategory() {
        Map<String, Long> map = new HashMap<>();
        List<Object[]> rows = roomTypeRepository.countRoomTypesGroupedByCategory();
        if (rows != null) {
            for (Object[] row : rows) {
                if (row[0] != null) {
                    map.put((String) row[0], ((Number) row[1]).longValue());
                }
            }
        }
        return map;
    }

    private RoomCategoryResponse toResponse(RoomCategory category, long roomTypeCount) {
        return new RoomCategoryResponse(
                category.getCategoryId(),
                category.getCategoryId(),
                category.getCode(),
                category.getName(),
                category.getDescription(),
                category.getTierLevel(),
                category.getCoverImageUrl(),
                category.isActive(),
                roomTypeCount,
                category.getCreatedAt(),
                category.getUpdatedAt()
        );
    }
}
