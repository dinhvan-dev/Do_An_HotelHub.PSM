package com.hotelhub.assistant.tool;

import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.service.RoomCategoryService;
import com.hotelhub.property.service.RoomTypeService;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RoomDetailTool {
    private final RoomTypeService types;
    private final RoomCategoryService categories;

    public RoomDetailTool(RoomTypeService types, RoomCategoryService categories) {
        this.types = types;
        this.categories = categories;
    }

    public CatalogPage<RoomTypeResponse> listTypes(String categoryId, Integer page) {
        int pageNumber = normalizePage(page);
        return page(types.getActiveRoomTypes(activeCategoryId(categoryId)), pageNumber, 20);
    }

    public CatalogPage<RoomCategoryResponse> listCategories(Integer page) {
        int pageNumber = normalizePage(page);
        return page(categories.getActiveRoomCategories(), pageNumber, 30);
    }

    public RoomTypeResponse detail(String id) {
        RoomTypeResponse type;
        try {
            type = types.getRoomTypeById(requireId(id));
        } catch (BusinessException e) {
            if (e.getErrorCode() == PropertyErrorCode.ROOM_TYPE_NOT_FOUND) {
                throw new BusinessException(AssistantErrorCode.ROOM_TYPE_NOT_FOUND);
            }
            throw e;
        }
        if (!type.active() || (type.roomCategoryId() != null && !isActiveCategory(type.roomCategoryId()))) {
            throw new BusinessException(AssistantErrorCode.ROOM_TYPE_NOT_FOUND);
        }
        return type;
    }

    String activeCategoryId(String categoryId) {
        if (categoryId == null) {
            return null;
        }
        String id = requireId(categoryId);
        if (!isActiveCategory(id)) {
            throw new BusinessException(AssistantErrorCode.ROOM_CATEGORY_NOT_FOUND);
        }
        return id;
    }

    private boolean isActiveCategory(String id) {
        try {
            return categories.getRoomCategoryById(id).active();
        } catch (BusinessException e) {
            if (e.getErrorCode() == PropertyErrorCode.ROOM_CATEGORY_NOT_FOUND) {
                return false;
            }
            throw e;
        }
    }

    static String requireId(String id) {
        if (id == null || id.isBlank() || id.length() > 128) {
            throw new BusinessException(AssistantErrorCode.INVALID_TOOL_INPUT);
        }
        return id.strip();
    }

    private static int normalizePage(Integer page) {
        if (page != null && page < 0) {
            throw new BusinessException(AssistantErrorCode.INVALID_TOOL_INPUT);
        }
        return page == null ? 0 : page;
    }

    private static <T> CatalogPage<T> page(List<T> items, int page, int size) {
        int start = (int) Math.min((long) page * size, items.size());
        int end = start + Math.min(size, items.size() - start);
        return new CatalogPage<>(List.copyOf(items.subList(start, end)), page, end < items.size());
    }

    public record CatalogPage<T>(List<T> items, int page, boolean hasNext) {}
}
