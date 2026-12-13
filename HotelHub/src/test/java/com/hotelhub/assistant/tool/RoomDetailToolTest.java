package com.hotelhub.assistant.tool;

import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.service.RoomCategoryService;
import com.hotelhub.property.service.RoomTypeService;
import org.junit.jupiter.api.Test;

import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RoomDetailToolTest {
    private final RoomTypeService types = mock(RoomTypeService.class);
    private final RoomCategoryService categories = mock(RoomCategoryService.class);
    private final RoomDetailTool details = new RoomDetailTool(types, categories);

    @Test
    void paginatesTheActiveCatalogAndRejectsNegativePages() {
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> details.listTypes(null, -1))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.INVALID_TOOL_INPUT));
        verifyNoInteractions(types, categories);

        when(types.getActiveRoomTypes(null)).thenReturn(IntStream.range(0, 21)
                .mapToObj(index -> type("type-" + index, null, true)).toList());

        assertThat(details.listTypes(null, null).items()).hasSize(20);
        assertThat(details.listTypes(null, 0).hasNext()).isTrue();
        assertThat(details.listTypes(null, 1).items()).extracting(RoomTypeResponse::roomTypeId).containsExactly("type-20");
        assertThat(details.listTypes(null, 1).hasNext()).isFalse();
        assertThat(details.listTypes(null, Integer.MAX_VALUE).items()).isEmpty();
    }

    @Test
    void detailUsesAnExactIdAndHidesInactiveTypesOrTheirInactiveCategories() {
        var active = type("type-1", "active-category", true);
        when(types.getRoomTypeById("type-1")).thenReturn(active);
        when(types.getRoomTypeById("type-2")).thenReturn(type("type-2", null, false));
        when(types.getRoomTypeById("type-3")).thenReturn(type("type-3", "inactive-category", true));
        when(types.getRoomTypeById("unknown")).thenThrow(new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
        when(categories.getRoomCategoryById("active-category")).thenReturn(category("active-category", true));
        when(categories.getRoomCategoryById("inactive-category")).thenReturn(category("inactive-category", false));

        assertThat(details.detail(" type-1 ")).isSameAs(active);
        for (String id : new String[]{"type-2", "type-3", "unknown"}) {
            assertThatExceptionOfType(BusinessException.class)
                    .isThrownBy(() -> details.detail(id))
                    .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.ROOM_TYPE_NOT_FOUND));
        }
    }

    private RoomTypeResponse type(String id, String category, boolean active) {
        return new RoomTypeResponse(id, id, id, id, null, category, null, null, null,
                null, null, null, null, null, null, null, null, active, null, null, null, null, null, null);
    }

    private RoomCategoryResponse category(String id, boolean active) {
        return new RoomCategoryResponse(id, id, id, id, null, null, null, active, 1, null, null);
    }
}
