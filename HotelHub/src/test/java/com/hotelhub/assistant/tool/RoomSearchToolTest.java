package com.hotelhub.assistant.tool;

import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.assistant.dto.response.RoomRecommendationResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.service.RoomCategoryService;
import com.hotelhub.property.service.RoomTypeService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RoomSearchToolTest {
    private final BookingService booking = mock(BookingService.class);
    private final RoomCategoryService categories = mock(RoomCategoryService.class);
    private final RoomSearchTool search = new RoomSearchTool(booking, new RoomDetailTool(mock(RoomTypeService.class), categories));
    private final LocalDate arrival = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(2);
    private final LocalDate departure = arrival.plusDays(1);

    @Test
    void filtersBedConfigurationBeforeTakingTheCheapestEight() {
        var twin = room("twin", 3, 1, "100", RoomViewType.GARDEN);
        twin.setBedConfiguration("2 giường đơn");
        var king = room("king", 3, 2, "120", RoomViewType.GARDEN);
        king.setBedConfiguration("1 King");
        var rooms = new java.util.ArrayList<>(java.util.Collections.nCopies(8, twin));
        rooms.add(king);
        when(booking.checkAvailability(arrival, departure, null)).thenReturn(rooms);
        var request = request(null);
        request.setBed(com.hotelhub.assistant.domain.BedPreference.DOUBLE);
        assertThat(search.search(request)).extracting(RoomRecommendationResponse::getBedConfiguration)
                .containsExactly("1 King");
    }

    @Test
    void excludesSampleInventoryFromBothCardsAndDrafts() {
        var sample = room("seed", 3, 2, "100", RoomViewType.OCEAN);
        sample.setRoomTypeCode("HH100-T040");
        var real = room("real", 3, 4, "200", RoomViewType.OCEAN);
        when(booking.checkAvailability(arrival, departure, null)).thenReturn(List.of(sample, real));
        assertThat(search.search(request(null))).singleElement().satisfies(card -> {
            assertThat(card.getRoomTypeId()).isEqualTo("real");
            assertThat(card.getAvailableRoomsCount()).isEqualTo(4);
        });
        assertThat(search.findExact(request(null), "seed")).isEmpty();
    }

    @Test
    void usesCheckoutCapacityAndFiltersByAvailabilityBudgetAndView() {
        when(categories.getRoomCategoryById("family")).thenReturn(category(true));
        when(booking.checkAvailability(arrival, departure, "family")).thenReturn(List.of(
                room("expensive", 3, 1, "1500000", RoomViewType.OCEAN),
                room("family-deluxe", 3, 2, "1300000", RoomViewType.OCEAN),
                room("sold-out", 3, 0, "900000", RoomViewType.OCEAN),
                room("too-small", 2, 1, "1000000", RoomViewType.OCEAN),
                room("other-view", 3, 1, "1000000", RoomViewType.GARDEN)));
        var request = new RoomSearchRequest(arrival, departure, 2, 1,
                new BigDecimal("1400000"), " family ", RoomViewType.OCEAN);

        assertThat(search.search(request)).extracting(RoomRecommendationResponse::getRoomTypeId)
                .containsExactly("family-deluxe");
        assertThat(search.findExact(request, "family-deluxe")).isPresent();
    }

    @Test
    void distinguishesAnUnknownOrInactiveCategoryFromAValidCategoryWithoutAvailability() {
        when(categories.getRoomCategoryById("family")).thenReturn(category(false));
        when(categories.getRoomCategoryById("unknown"))
                .thenThrow(new BusinessException(PropertyErrorCode.ROOM_CATEGORY_NOT_FOUND));

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> search.search(request("family")))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.ROOM_CATEGORY_NOT_FOUND));
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> search.search(request("unknown")))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.ROOM_CATEGORY_NOT_FOUND));
        verifyNoInteractions(booking);

        when(categories.getRoomCategoryById("family")).thenReturn(category(true));
        when(booking.checkAvailability(arrival, departure, "family")).thenReturn(List.of());
        assertThat(search.search(request("family"))).isEmpty();
    }

    @Test
    void rejectsInvalidStayBeforeQueryingTheCatalogOrAvailability() {
        var request = request("family");
        request.setCheckOutDate(arrival.minusDays(1));

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> search.search(request))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.INVALID_SEARCH));
        verifyNoInteractions(booking, categories);
    }

    private RoomSearchRequest request(String category) {
        return new RoomSearchRequest(arrival, departure, 2, 1, null, category, null);
    }

    private RoomCategoryResponse category(boolean active) {
        return new RoomCategoryResponse("family", "family", "FAM", "Family", null, 1, null, active, 1, null, null);
    }

    private RoomAvailabilityResponse room(String id, int capacity, int available, String price, RoomViewType view) {
        return RoomAvailabilityResponse.builder().roomTypeId(id).maxOccupancy(capacity)
                .extraAdultsAllowed(0).extraChildrenAllowed(0).availableRoomsCount(available)
                .basePrice(new BigDecimal(price)).viewType(view).build();
    }
}
