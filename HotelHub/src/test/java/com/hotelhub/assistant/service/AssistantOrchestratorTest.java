package com.hotelhub.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.assistant.client.AiClient;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.config.AssistantPromptProvider;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.ChatMissingField;
import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.assistant.dto.response.RoomRecommendationResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.tool.BookingTool;
import com.hotelhub.assistant.tool.HotelPolicyTool;
import com.hotelhub.assistant.tool.RoomDetailTool;
import com.hotelhub.assistant.tool.RoomSearchTool;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.service.RoomCategoryService;
import com.hotelhub.property.service.RoomTypeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AssistantOrchestratorTest {
    private static final DateTimeFormatter CHAT_DATE = DateTimeFormatter.ofPattern("d/M/uuuu");
    private final AiClient ai = mock(AiClient.class);
    private final ChatMemoryService memory = mock(ChatMemoryService.class);
    private final ToolExecutor tools = mock(ToolExecutor.class);
    private final ToolExecutor.Session session = mock(ToolExecutor.Session.class);
    private final AssistantPromptProvider prompts = mock(AssistantPromptProvider.class);
    private final AssistantOrchestrator orchestrator = new AssistantOrchestrator(ai, memory, tools, prompts,
            new AiResponseValidator(new ObjectMapper()), new AssistantResponseAssembler(new BookingTool()));

    @Test
    void categorySuggestionUsesTheCurrentCatalogAndPreservesSearchMemoryWithoutGemini() {
        var categories = mock(RoomCategoryService.class);
        var catalog = new RoomDetailTool(mock(RoomTypeService.class), categories);
        var category = new RoomCategoryResponse("id", null, "code", "Hạng ven vườn", null, 1, null, true, 1, null, null);
        when(categories.getActiveRoomCategories()).thenReturn(List.of(category));
        var local = localTools(mock(RoomSearchTool.class), catalog, mock(HotelPolicyTool.class)).newSession();
        when(tools.newSession()).thenReturn(local);
        var state = new RoomSearchMemory(null, null, 3, 1, null, null, null, null);
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), state, 8L));
        String question = "Resort có những hạng phòng nào?";

        var reply = orchestrator.run("owner", "conversation", question);

        assertThat(reply.getIntent()).isEqualTo(ChatIntent.ROOM_DETAIL);
        assertThat(reply.getMessage()).contains("Hạng ven vườn");
        assertThat(reply.getRooms()).isEmpty();
        assertThat(reply.getActions()).isEmpty();
        verify(memory).saveTurn("owner", "conversation", 8L, question, reply.getMessage(), state);
        verify(categories).getActiveRoomCategories();
        verifyNoInteractions(ai, prompts);
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> local.quickLookup(ToolExecutor.QuickLookup.HOTEL_POLICY))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(AssistantErrorCode.TOOL_LIMIT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Giờ nhận và trả phòng là mấy giờ?", "Giờ nhận phòng?", "Giờ trả phòng?",
            "Theo chính sách resort tôi cần trả phòng trước mấy giờ?", "Check-in từ mấy giờ ạ?"})
    void policySuggestionUsesConfiguredTextAndSavesTheNewConversationWithoutGemini(String question) {
        var policy = mock(HotelPolicyTool.class);
        when(policy.getPolicy()).thenReturn("Giờ nhận phòng theo chính sách hiện tại.");
        when(tools.newSession()).thenReturn(localTools(mock(RoomSearchTool.class), mock(RoomDetailTool.class), policy).newSession());
        when(memory.context("owner", null)).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));
        when(memory.saveTurn("owner", null, null, question, "Giờ nhận phòng theo chính sách hiện tại.", RoomSearchMemory.EMPTY))
                .thenReturn("new-id");

        var reply = orchestrator.run("owner", null, question);

        assertThat(reply.getIntent()).isEqualTo(ChatIntent.HOTEL_POLICY);
        assertThat(reply.getMessage()).isEqualTo("Giờ nhận phòng theo chính sách hiện tại.");
        assertThat(reply.getConversationId()).isEqualTo("new-id");
        verifyNoInteractions(ai, prompts);
    }

    @Test
    void roomTypeQuestionUsesTheCatalogWithoutGemini() {
        var types = mock(RoomTypeService.class);
        var catalog = new RoomDetailTool(types, mock(RoomCategoryService.class));
        when(tools.newSession()).thenReturn(localTools(mock(RoomSearchTool.class), catalog, mock(HotelPolicyTool.class)).newSession());
        when(memory.context("owner", null)).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));

        var response = orchestrator.run("owner", null, "Resort có những loại phòng nào?");

        assertThat(response.getIntent()).isEqualTo(ChatIntent.ROOM_DETAIL);
        verify(types).getActiveRoomTypes(null);
        verifyNoInteractions(ai, prompts);
    }

    @Test
    void asksForAllRequiredFieldsForTheOpenSearchSuggestion() {
        var search = mock(RoomSearchTool.class);
        when(tools.newSession()).thenReturn(localTools(search, mock(RoomDetailTool.class), mock(HotelPolicyTool.class)).newSession());
        when(memory.context("owner", null)).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));

        var response = orchestrator.run("owner", null, "Tôi muốn tìm phòng trống.");

        assertThat(response.getMissingFields()).containsExactly(ChatMissingField.CHECK_IN_DATE, ChatMissingField.CHECK_OUT_DATE,
                ChatMissingField.ADULTS, ChatMissingField.CHILDREN);
        assertThat(response.getRooms()).isEmpty();
        verifyNoInteractions(ai, prompts, search);
    }

    @Test
    void guestSuggestionAndFormattedReplyReturnAvailableRoomsWithoutGemini() {
        var bookings = mock(BookingService.class);
        var catalog = new RoomDetailTool(mock(RoomTypeService.class), mock(RoomCategoryService.class));
        var local = localTools(new RoomSearchTool(bookings, catalog), catalog, mock(HotelPolicyTool.class));
        when(tools.newSession()).thenAnswer(invocation -> local.newSession());
        var checkIn = ChatMemoryService.today().plusDays(7);
        var checkOut = checkIn.plusDays(1);
        when(bookings.checkAvailability(checkIn, checkOut, null)).thenReturn(List.of(
                RoomAvailabilityResponse.builder().roomTypeId("type-1").roomTypeName("Deluxe")
                        .basePrice(new BigDecimal("1300000")).availableRoomsCount(1).maxOccupancy(3).build()));
        var state = new RoomSearchMemory(null, null, 2, null, null, null, null, null);
        when(memory.context("owner", null)).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), state, 2L));
        String question = "Tìm phòng cho 2 người lớn";
        var first = orchestrator.run("owner", null, question);

        assertThat(first.getMissingFields()).containsExactly(ChatMissingField.CHECK_IN_DATE,
                ChatMissingField.CHECK_OUT_DATE, ChatMissingField.CHILDREN);
        verify(memory).saveTurn("owner", null, null, question, first.getMessage(), state);
        verifyNoInteractions(bookings);

        var example = first.getMessage().split("[“”]")[1];
        var second = orchestrator.run("owner", "conversation", example);
        verify(bookings).checkAvailability(checkIn, checkOut, null);
        assertThat(second.getRooms()).hasSize(1);
        var payload = second.getActions().getFirst().getPayload();
        assertThat(payload.getRoomTypeId()).isEqualTo("type-1");
        assertThat(payload.getAdults()).isEqualTo(2);
        assertThat(payload.getChildren()).isZero();
        verify(memory).saveTurn("owner", "conversation", 2L, example, second.getMessage(),
                new RoomSearchMemory(checkIn, checkOut, 2, 0, null, null, null, null));
        verifyNoInteractions(ai, prompts);
    }

    @Test
    void asksForTheMissingCheckInThenSearchesWithTheRememberedCheckOutAndGuestsWithoutGemini() {
        var bookings = mock(BookingService.class);
        var catalog = new RoomDetailTool(mock(RoomTypeService.class), mock(RoomCategoryService.class));
        var local = localTools(new RoomSearchTool(bookings, catalog), catalog, mock(HotelPolicyTool.class));
        when(tools.newSession()).thenAnswer(invocation -> local.newSession());

        var checkIn = ChatMemoryService.today().plusDays(7);
        var checkOut = checkIn.plusDays(2);
        var partialSearch = new RoomSearchMemory(null, checkOut, 2, 0, null, null, null, null);
        when(memory.context("owner", "conversation")).thenReturn(
                new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, 2L),
                new ChatMemoryService.Context(List.of(), partialSearch, 4L));
        when(bookings.checkAvailability(checkIn, checkOut, null)).thenReturn(List.of(
                RoomAvailabilityResponse.builder().roomTypeId("type-1").roomTypeName("Deluxe")
                        .basePrice(new BigDecimal("1300000")).availableRoomsCount(1).maxOccupancy(3).build()));

        String question = "Tôi muốn tìm phòng cho 2 người lớn, không có trẻ em, trả ngày " + CHAT_DATE.format(checkOut) + ".";
        var clarification = orchestrator.run("owner", "conversation", question);

        assertThat(clarification.getMissingFields()).containsExactly(ChatMissingField.CHECK_IN_DATE);
        assertThat(clarification.getMessage()).contains("ngày nhận phòng");
        assertThat(clarification.getRooms()).isEmpty();
        verify(memory).saveTurn("owner", "conversation", 2L, question, clarification.getMessage(), partialSearch);
        verifyNoInteractions(bookings);

        String answer = "Ngày nhận phòng là " + CHAT_DATE.format(checkIn) + ".";
        var result = orchestrator.run("owner", "conversation", answer);

        verify(bookings).checkAvailability(checkIn, checkOut, null);
        assertThat(result.getMissingFields()).isEmpty();
        assertThat(result.getRooms()).hasSize(1);
        var payload = result.getActions().getFirst().getPayload();
        assertThat(payload.getAdults()).isEqualTo(2);
        assertThat(payload.getChildren()).isZero();
        verify(memory).saveTurn("owner", "conversation", 4L, answer, result.getMessage(),
                new RoomSearchMemory(checkIn, checkOut, 2, 0, null, null, null, null));
        verifyNoInteractions(ai, prompts);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Nhận ngày %s, trả ngày %s, 2 người lớn, không có trẻ em. | 0 | true
            Tìm phòng từ %s đến %s cho 2 người lớn, 1 trẻ em. | 1 | true
            Tìm phòng từ %s đến %s cho 2 người lớn, không có trẻ em, tối đa 1.000 đồng/đêm. | 0 | false
            """)
    void searchesDatedRequestsUsingHotelHubPricesAndTheGivenBudget(String template, int children, boolean hasMatch) {
        var bookings = mock(BookingService.class);
        var catalog = new RoomDetailTool(mock(RoomTypeService.class), mock(RoomCategoryService.class));
        when(tools.newSession()).thenReturn(localTools(new RoomSearchTool(bookings, catalog), catalog,
                mock(HotelPolicyTool.class)).newSession());
        when(memory.context("owner", null)).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));
        var checkIn = ChatMemoryService.today().plusDays(7);
        var checkOut = checkIn.plusDays(2);
        when(bookings.checkAvailability(checkIn, checkOut, null)).thenReturn(List.of(
                RoomAvailabilityResponse.builder().roomTypeId("type-1").roomTypeName("Deluxe")
                        .basePrice(new BigDecimal("1300000")).availableRoomsCount(1).maxOccupancy(3).build()));
        String question = template.formatted(CHAT_DATE.format(checkIn), CHAT_DATE.format(checkOut));

        var response = orchestrator.run("owner", null, question);

        assertThat(response.getMissingFields()).isEmpty();
        if (hasMatch) {
            assertThat(response.getRooms()).singleElement().satisfies(room -> {
                assertThat(room.getRoomTypeId()).isEqualTo("type-1");
                assertThat(room.getBasePricePerNight()).isEqualByComparingTo("1300000");
                assertThat(room.getChildren()).isEqualTo(children);
            });
        } else {
            assertThat(response.getRooms()).isEmpty();
            assertThat(response.getMessage()).contains("Chưa tìm thấy loại phòng phù hợp");
        }
        var budget = hasMatch ? null : new BigDecimal("1000");
        verify(memory).saveTurn("owner", null, null, question, response.getMessage(),
                new RoomSearchMemory(checkIn, checkOut, 2, children, budget, null, null, null));
        verify(bookings).checkAvailability(checkIn, checkOut, null);
        verifyNoInteractions(ai, prompts);
    }

    @Test
    void explainsInvalidDatesInTheChatAndPreservesTheLastValidCriteria() {
        var checkIn = ChatMemoryService.today().plusDays(7);
        var checkOut = checkIn.plusDays(2);
        var state = new RoomSearchMemory(null, checkOut, 2, 0, null, null, null, null);
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), state, 4L));
        when(tools.newSession()).thenReturn(session);
        String message = "Nhận ngày %s, trả ngày %s, 2 người lớn, không có trẻ em."
                .formatted(CHAT_DATE.format(checkOut), CHAT_DATE.format(checkIn));

        var response = orchestrator.run("owner", "conversation", message);

        assertThat(response.getMessage()).contains("Ngày trả phòng phải sau ngày nhận phòng");
        assertThat(response.getRooms()).isEmpty();
        assertThat(response.getActions()).isEmpty();
        verify(memory).saveTurn("owner", "conversation", 4L, message, response.getMessage(), state);
        verifyNoInteractions(ai, prompts, session);
    }

    @Test
    void handlesNaturalSearchThenCompletesOnlyTheMissingField() {
        var start = ChatMemoryService.today().plusDays(7);
        var end = start.plusDays(2);
        String message = "Còn phòng nào cho 2 người lớn từ %s đến %s, giá dưới 3 triệu mỗi đêm?"
                .formatted(CHAT_DATE.format(start), CHAT_DATE.format(end));
        when(tools.newSession()).thenReturn(session);
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));
        var reply = orchestrator.run("owner", "conversation", message);
        assertThat(reply.getMissingFields()).containsExactly(ChatMissingField.CHILDREN);
        assertThat(reply.getSuggestedQuestions()).contains("Không có trẻ em");
        var state = new RoomSearchMemory(start, end, 2, null, BigDecimal.valueOf(2999999), null, null, null);
        verify(memory).saveTurn("owner", "conversation", null, message, reply.getMessage(), state);
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), state, 2L));
        orchestrator.run("owner", "conversation", "Không có trẻ em");
        var request = ArgumentCaptor.forClass(RoomSearchRequest.class);
        verify(session).searchWithMemory(request.capture());
        assertThat(request.getValue().getCheckInDate()).isEqualTo(start);
        assertThat(request.getValue().getCheckOutDate()).isEqualTo(end);
        assertThat(request.getValue().getChildren()).isZero();
        assertThat(request.getValue().getMaxPricePerNight()).isEqualByComparingTo("2999999");
        verifyNoInteractions(ai, prompts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1tr5", "1,5 triệu", "1.500.000 đồng"})
    void acceptsLocalBudgetAndView(String amount) {
        var search = VietnameseRoomSearch.parse("ngày mai ở 2 đêm, chỉ 2 người lớn, hướng biển, tối đa " + amount,
                RoomSearchMemory.EMPTY).orElseThrow().getSearchUpdate();
        assertThat(search.getCheckOutDate()).isEqualTo(ChatMemoryService.today().plusDays(3));
        assertThat(search.getChildren()).isZero();
        assertThat(search.getViewType().name()).isEqualTo("OCEAN");
        assertThat(search.getMaxPricePerNight()).isEqualByComparingTo("1500000");
    }

    @Test
    void doesNotDropNegationsOrUnknownRestrictions() {
        for (String text : List.of("không muốn hướng biển", "2 người lớn 2 phòng", "cho 2 người có giường tầng",
                "dưới 2 triệu cho cả kỳ nghỉ", "hướng biển hoặc hướng vườn")) {
            assertThat(VietnameseRoomSearch.parse(text, RoomSearchMemory.EMPTY)).as(text).isEmpty();
        }
    }

    @Test
    void resolvesCategoryFromTheCurrentCatalogAndSavesOtherFilters() {
        var categories = mock(RoomCategoryService.class);
        var catalog = new RoomDetailTool(mock(RoomTypeService.class), categories);
        var category = new RoomCategoryResponse("standard", null, "std", "Tiêu chuẩn", null, 1, null, true, 1, null, null);
        when(categories.getActiveRoomCategories()).thenReturn(List.of(category));
        when(tools.newSession()).thenReturn(localTools(mock(RoomSearchTool.class), catalog, mock(HotelPolicyTool.class)).newSession());
        when(memory.context("owner", null)).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));
        String question = "Tìm phòng tiêu chuẩn cho 2 người lớn, giường đôi";
        var reply = orchestrator.run("owner", null, question);
        assertThat(reply.getMissingFields()).contains(ChatMissingField.CHECK_IN_DATE);
        verify(memory).saveTurn("owner", null, null, question, reply.getMessage(),
                new RoomSearchMemory(null, null, 2, null, null, "standard", null, null,
                        com.hotelhub.assistant.domain.BedPreference.DOUBLE));
        verifyNoInteractions(ai);
    }

    @Test
    void aCompoundRequestStillGoesToGemini() {
        String question = "Xin chào, resort có những hạng phòng nào phù hợp cho gia đình có trẻ nhỏ?";
        prepare(question, "{\"intent\":\"ROOM_DETAIL\",\"missingFields\":[]}");
        orchestrator.run("owner", "conversation", question);

        verify(ai).chat("System prompt", List.of(), question, session);
    }

    private ToolExecutor localTools(RoomSearchTool search, RoomDetailTool catalog, HotelPolicyTool policy) {
        var props = new AiProperties(2000, 12, 10, 15, Duration.ofSeconds(10), Duration.ofSeconds(2), 1, 1, 1, false, 4000);
        return new ToolExecutor(search, catalog, policy, props);
    }

    @Test
    void greetsWithoutCallingGeminiOrCreatingRoomsAndActions() {
        when(tools.newSession()).thenReturn(session);
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));
        String greeting = "Xin chào!";
        var response = orchestrator.run("owner", "conversation", greeting);

        assertThat(response.getIntent()).isEqualTo(ChatIntent.GENERAL_CHAT);
        assertThat(response.getMessage()).startsWith("Xin chào");
        assertThat(response.getRooms()).isEmpty();
        assertThat(response.getActions()).isEmpty();
        verifyNoInteractions(ai, prompts);
        verify(memory).saveTurn("owner", "conversation", null, greeting, response.getMessage(), RoomSearchMemory.EMPTY);
    }

    @Test
    void asksOnlyForTheCheckInDateWhenAllOtherFieldsAreKnown() {
        var checkOut = ChatMemoryService.today().plusDays(7);
        prepare("""
                {"intent":"SEARCH_ROOM","missingFields":["CHECK_IN_DATE"],
                 "searchUpdate":{"checkOutDate":"%s","adults":2,"children":0}}
                """.formatted(checkOut));
        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getMissingFields()).containsExactly(ChatMissingField.CHECK_IN_DATE);
        assertThat(response.getMessage()).contains("ngày nhận phòng").doesNotContain("số người lớn");
        assertThat(response.getRooms()).isEmpty();
    }

    @Test
    void dropsUnapprovedModelContentAndActionsFromTheResponseAndHistory() {
        String marker = "TEST_INTERNAL_PROMPT_MARKER";
        prepare("""
                {"intent":"GENERAL_CHAT","missingFields":[],"message":"%s","actions":[{"type":"CONFIRM_BOOKING"}]}
                """.formatted(marker));
        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getIntent()).isEqualTo(ChatIntent.UNKNOWN);
        assertThat(response.getMessage()).doesNotContain(marker);
        assertThat(response.getActions()).isEmpty();
        verify(memory).saveTurn("owner", "conversation", null, "Tìm phòng", response.getMessage(), RoomSearchMemory.EMPTY);
    }

    @Test
    void doesNotPersistOrPublishASelectionWithoutCatalogEvidence() {
        prepare("""
                {"intent":"BOOKING_DRAFT","missingFields":[],"searchUpdate":{"selectedRoomTypeId":"unverified-type"}}
                """);
        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getRooms()).isEmpty();
        assertThat(response.getActions()).isEmpty();
        assertThat(response.getMessage()).doesNotContain("unverified-type");
        verify(memory).saveTurn("owner", "conversation", null, "Tìm phòng", response.getMessage(), RoomSearchMemory.EMPTY);
    }

    @Test
    void usesBackendResultsForTextAndCardsEvenWhenTheModelInventsRoomData() {
        prepare("""
                {"intent":"SEARCH_ROOM","missingFields":[],"rooms":[{
                  "roomTypeId":"invented","basePricePerNight":999,"availableRoomsCount":42,"coverImageUrl":"https://example.invalid/fake"
                }]}
                """);
        when(session.lastSearch()).thenReturn(new ToolExecutor.Result<>(
                ToolExecutor.Status.SUCCESS, List.of(room()), null, null));

        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getMessage()).contains("1 lựa chọn").doesNotContain("999");
        assertThat(response.getIntent()).isEqualTo(ChatIntent.SEARCH_ROOM);
        assertThat(response.getRooms()).extracting(RoomRecommendationResponse::getBasePricePerNight)
                .containsExactly(new BigDecimal("1600000"));
        assertThat(response.getRooms()).extracting(RoomRecommendationResponse::getCoverImageUrl,
                RoomRecommendationResponse::getAvailableRoomsCount).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("/rooms/deluxe.webp", 1));
        assertThat(response.getActions().getFirst().getPayload().getRoomTypeId()).isEqualTo("deluxe");
        assertThat(new ObjectMapper().valueToTree(response.getActions().getFirst().getType()).asText())
                .isEqualTo("PREPARE_BOOKING_DRAFT");
        verify(memory).saveTurn("owner", "conversation", null, "Tìm phòng", response.getMessage(), RoomSearchMemory.EMPTY);
    }

    @Test
    void distinguishesFailedSearchFromAnEmptyResultWithoutRequiringModelText() {
        prepare(null);
        when(session.lastSearch()).thenReturn(new ToolExecutor.Result<>(
                ToolExecutor.Status.EMPTY, List.of(), null, null));

        assertThat(orchestrator.run("owner", "conversation", "Tìm phòng").getMessage()).contains("Chưa tìm thấy");

        when(session.lastSearch()).thenReturn(new ToolExecutor.Result<>(
                ToolExecutor.Status.UNAVAILABLE, null, 9015, "Chưa thể truy xuất dữ liệu HotelHub"));
        assertThat(orchestrator.run("owner", "conversation", "Tìm phòng").getMessage()).contains("chưa thể kiểm tra");
    }

    @Test
    void explainsInvalidCategoryWithoutReturningStaleCards() {
        prepare("Tôi tìm thấy phòng khác.");
        when(session.lastSearch()).thenReturn(new ToolExecutor.Result<>(
                ToolExecutor.Status.NOT_FOUND, null, 9013, "Không tìm thấy hạng phòng đang kinh doanh với mã đã chọn"));

        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getMessage()).contains("Không tìm thấy hạng phòng");
        assertThat(response.getRooms()).isEmpty();
        assertThat(response.getActions()).isEmpty();
    }

    @Test
    void preservesClarificationAndStoresNoRoomContext() {
        prepare("""
                {"intent":"SEARCH_ROOM","missingFields":["ADULTS","CHILDREN"]}
                """);

        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getMessage()).contains("số người lớn", "số trẻ em");
        assertThat(response.getMissingFields()).containsExactly(ChatMissingField.ADULTS, ChatMissingField.CHILDREN);
        assertThat(response.getActions()).isEmpty();
        verify(memory).saveTurn("owner", "conversation", null, "Tìm phòng", response.getMessage(), RoomSearchMemory.EMPTY);
    }

    @Test
    void fallsBackToAQuestionWithoutPublishingUnverifiedText() {
        prepare("Chỉ còn 2 phòng Tổng thống giá 999 đồng.");

        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getIntent()).isEqualTo(ChatIntent.UNKNOWN);
        assertThat(response.getMessage()).startsWith("Bạn muốn").doesNotContain("999", "Tổng thống");
        assertThat(response.getRooms()).isEmpty();
        assertThat(response.getActions()).isEmpty();
        verify(memory).saveTurn("owner", "conversation", null, "Tìm phòng", response.getMessage(), RoomSearchMemory.EMPTY);
    }

    @Test
    void returnsTheBackendPolicyAfterMalformedModelOutput() {
        prepare("{");
        when(session.lastLookup()).thenReturn(new ToolExecutor.Lookup(ChatIntent.HOTEL_POLICY,
                new ToolExecutor.Result<>(ToolExecutor.Status.SUCCESS, "Chính sách HotelHub đã cấu hình.", null, null)));

        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        assertThat(response.getIntent()).isEqualTo(ChatIntent.HOTEL_POLICY);
        assertThat(response.getMessage()).isEqualTo("Chính sách HotelHub đã cấu hình.");
    }

    @Test
    void rechecksBusinessAvailabilityUsingTheNewDateAndRememberedGuestCount() {
        var checkIn = ChatMemoryService.today().plusDays(7);
        var checkOut = checkIn.plusDays(1);
        var budget = new BigDecimal("100001");
        var stored = new RoomSearchMemory(checkIn, checkOut, 4, 0, budget, null, null, null);
        var requestedCheckOut = checkOut.plusDays(1);
        prepare("""
                {"intent":"SEARCH_ROOM","missingFields":["ADULTS"],
                 "searchUpdate":{"checkOutDate":"%s"}}
                """.formatted(requestedCheckOut));
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), stored, 20L));
        when(memory.describe(stored)).thenReturn("");
        when(session.lastAppliedSearch()).thenReturn(new RoomSearchRequest(checkIn, checkOut, 2, 0, null, null, null));

        orchestrator.run("owner", "conversation", "Tìm phòng");

        var criteria = ArgumentCaptor.forClass(RoomSearchRequest.class);
        verify(session).searchWithMemory(criteria.capture());
        assertThat(criteria.getValue().getCheckOutDate()).isEqualTo(requestedCheckOut);
        assertThat(criteria.getValue().getAdults()).isEqualTo(4);
        assertThat(criteria.getValue().getMaxPricePerNight()).isEqualByComparingTo(budget);
    }

    @Test
    void keepsASelectedRoomOnlyWhenThereIsMatchingBusinessEvidence() {
        prepare("""
                {"intent":"BOOKING_DRAFT","missingFields":[],"searchUpdate":{"selectedRoomTypeId":"deluxe"}}
                """);
        when(session.lastSearch()).thenReturn(new ToolExecutor.Result<>(
                ToolExecutor.Status.SUCCESS, List.of(room()), null, null));

        var response = orchestrator.run("owner", "conversation", "Tìm phòng");

        verify(memory).saveTurn("owner", "conversation", null, "Tìm phòng", response.getMessage(),
                new RoomSearchMemory(null, null, null, null, null, null, null, "deluxe"));
    }

    private void prepare(String modelAnswer) {
        prepare("Tìm phòng", modelAnswer);
    }

    private void prepare(String question, String modelAnswer) {
        when(tools.newSession()).thenReturn(session);
        when(prompts.currentSystemPrompt()).thenReturn("System prompt");
        when(memory.context("owner", "conversation")).thenReturn(new ChatMemoryService.Context(List.of(), RoomSearchMemory.EMPTY, null));
        when(memory.describe(RoomSearchMemory.EMPTY)).thenReturn("");
        when(ai.chat("System prompt", List.of(), question, session)).thenReturn(modelAnswer);
    }

    private RoomRecommendationResponse room() {
        return new RoomRecommendationResponse("deluxe", "Deluxe", "Thượng hạng", "OCEAN",
                new BigDecimal("1600000"), 2, 0, 0, 1, "/rooms/deluxe.webp", Set.of(),
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2), 2, 0, "1 King", 32.0);
    }
}
