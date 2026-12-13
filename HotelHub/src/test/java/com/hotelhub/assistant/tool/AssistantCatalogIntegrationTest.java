package com.hotelhub.assistant.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.assistant.service.AiResponseValidator;
import com.hotelhub.assistant.service.AssistantResponseAssembler;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.service.RoomCategoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class AssistantCatalogIntegrationTest {
    @Autowired ToolExecutor tools;
    @Autowired RoomCategoryService categories;
    @Autowired ObjectMapper mapper;
    @Autowired BookingService bookings;
    @Autowired AssistantResponseAssembler assembler;
    @Autowired AiResponseValidator validator;

    @Test
    void catalogCallbackReturnsTheActiveCategoriesFromHotelHub() throws IOException {
        var callback = Arrays.stream(tools.newSession().callbacks())
                .filter(candidate -> candidate.getToolDefinition().name().equals("getRoomCategories"))
                .findFirst().orElseThrow();
        var expected = categories.getActiveRoomCategories().stream().limit(30)
                .map(RoomCategoryResponse::categoryId).toList();

        var output = mapper.readTree(callback.call("{}"));
        var ids = StreamSupport.stream(output.path("data").path("items").spliterator(), false)
                .map(item -> item.path("categoryId").asText()).toList();

        assertThat(output.path("status").asText()).isEqualTo(expected.isEmpty() ? "EMPTY" : "SUCCESS");
        assertThat(ids).containsExactlyElementsOf(expected);
    }

    @Test
    void serializesRealAvailabilityAndBookingActionsAfterAnInvalidModelReply() throws IOException {
        var checkIn = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(7);
        var checkOut = checkIn.plusDays(1);
        var available = bookings.checkAvailability(checkIn, checkOut, null).stream()
                .filter(room -> room.getAvailableRoomsCount() != null && room.getAvailableRoomsCount() > 0)
                .filter(room -> room.getMaxOccupancy() != null && room.getMaxOccupancy() >= 1 && room.getBasePrice() != null)
                .collect(Collectors.toMap(RoomAvailabilityResponse::getRoomTypeId, Function.identity()));
        var session = tools.newSession();
        var callback = Arrays.stream(session.callbacks())
                .filter(candidate -> candidate.getToolDefinition().name().equals("searchAvailableRooms"))
                .findFirst().orElseThrow();
        callback.call(mapper.writeValueAsString(Map.of("checkInDate", checkIn.toString(),
                "checkOutDate", checkOut.toString(), "adults", 1, "children", 0)));

        var response = assembler.assemble("conversation", validator.validate("Giá 999 đồng."), session);
        var data = mapper.valueToTree(ApiResponse.success(response)).path("data");

        assertThat(data.path("intent").asText()).isEqualTo("SEARCH_ROOM");
        assertThat(data.path("rooms").size()).isEqualTo(Math.min(8, available.size()));
        assertThat(data.path("actions").size()).isEqualTo(data.path("rooms").size());
        for (int index = 0; index < data.path("rooms").size(); index++) {
            var room = data.path("rooms").get(index);
            var id = room.path("roomTypeId").asText();
            var expected = available.get(id);
            assertThat(expected).isNotNull();
            assertThat(room.path("basePricePerNight").decimalValue()).isEqualByComparingTo(expected.getBasePrice());
            assertThat(room.path("availableRoomsCount").asInt()).isEqualTo(expected.getAvailableRoomsCount());
            assertThat(room.path("coverImageUrl").asText(null)).isEqualTo(expected.getCoverImageUrl());
            var action = data.path("actions").get(index);
            assertThat(action.path("type").asText()).isEqualTo("PREPARE_BOOKING_DRAFT");
            assertThat(action.path("payload").path("roomTypeId").asText()).isEqualTo(id);
            assertThat(action.path("payload").path("checkInDate").asText()).isEqualTo(checkIn.toString());
        }
    }
}
