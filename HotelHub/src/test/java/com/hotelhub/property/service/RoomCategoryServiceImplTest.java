package com.hotelhub.property.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.RoomCategory;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryCreateRequest;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.repository.RoomCategoryRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RoomCategoryServiceImplTest {

    private final RoomCategoryRepository categoryRepository = mock(RoomCategoryRepository.class);
    private final RoomTypeRepository roomTypeRepository = mock(RoomTypeRepository.class);
    private final RoomCategoryServiceImpl service = new RoomCategoryServiceImpl(categoryRepository, roomTypeRepository);

    @Test
    void createCategoryNormalizesCodeAndSaves() {
        when(categoryRepository.existsByCodeAndDeletedFalse("DLX")).thenReturn(false);
        when(categoryRepository.save(any(RoomCategory.class))).thenAnswer(inv -> {
            RoomCategory c = inv.getArgument(0);
            c.setId("cat-dlx");
            return c;
        });

        RoomCategoryCreateRequest req = new RoomCategoryCreateRequest(
                "dlx", "Deluxe", "Hạng phòng cao cấp", 3, null, true
        );
        RoomCategoryResponse res = service.createRoomCategory(req);

        assertEquals("cat-dlx", res.id());
        assertEquals("DLX", res.code());
        assertEquals("Deluxe", res.name());
        assertEquals(3, res.tierLevel());
        assertEquals(0L, res.roomTypeCount());
    }

    @Test
    void createCategoryRejectsDuplicateCode() {
        when(categoryRepository.existsByCodeAndDeletedFalse("STD")).thenReturn(true);

        RoomCategoryCreateRequest req = new RoomCategoryCreateRequest("STD", "Standard", null, 1, null, true);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createRoomCategory(req));
        assertEquals(PropertyErrorCode.ROOM_CATEGORY_CODE_ALREADY_EXISTS, ex.getErrorCode());
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void deleteCategoryBlocksWhenRoomTypesStillExist() {
        RoomCategory category = RoomCategory.builder().categoryId("cat-1").code("DLX").name("Deluxe").build();
        when(categoryRepository.findByIdAndDeletedFalse("cat-1")).thenReturn(Optional.of(category));
        when(roomTypeRepository.countByRoomCategoryIdAndDeletedFalse("cat-1")).thenReturn(2L);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.deleteRoomCategory("cat-1"));
        assertEquals(PropertyErrorCode.CANNOT_DELETE_ROOM_CATEGORY_IN_USE, ex.getErrorCode());
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void deleteCategorySoftDeletesWhenUnused() {
        RoomCategory category = RoomCategory.builder().categoryId("cat-2").code("SUP").name("Superior").active(true).build();
        when(categoryRepository.findByIdAndDeletedFalse("cat-2")).thenReturn(Optional.of(category));
        when(roomTypeRepository.countByRoomCategoryIdAndDeletedFalse("cat-2")).thenReturn(0L);

        service.deleteRoomCategory("cat-2");

        assertTrue(category.isDeleted());
        assertFalse(category.isActive());
        verify(categoryRepository).save(category);
    }
}
