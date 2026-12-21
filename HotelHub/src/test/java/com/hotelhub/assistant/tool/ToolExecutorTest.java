package com.hotelhub.assistant.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.service.RoomCategoryService;
import com.hotelhub.property.service.RoomTypeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.tool.DefaultToolCallingManager;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.io.ClassPathResource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class ToolExecutorTest {
    private final BookingService booking = mock(BookingService.class);
    private final RoomDetailTool catalog = new RoomDetailTool(mock(RoomTypeService.class), mock(RoomCategoryService.class));
    private final ObjectMapper mapper = new ObjectMapper();
    private final LocalDate arrival = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(2);
    private final LocalDate departure = arrival.plusDays(1);

    @Test
    void exposesOnlyTheFiveHotelHubReadTools() throws IOException {
        assertThat(executor(6).newSession().callbacks())
                .extracting(callback -> callback.getToolDefinition().name())
                .containsExactlyInAnyOrder("searchAvailableRooms", "getRoomTypes", "getRoomCategories",
                        "getRoomDetails", "getHotelPolicy");
    }

    @Test
    void invalidJsonConsumesAnAttemptBeforeTheBusinessServiceRuns(CapturedOutput output) throws IOException {
        var session = executor(1).newSession();
        var callback = tool(session, "searchAvailableRooms");

        assertThat(result(callback, "{").path("status").asText()).isEqualTo("INVALID_INPUT");
        assertThat(session.lastSearch().status()).isEqualTo(ToolExecutor.Status.INVALID_INPUT);
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> callback.call(validSearch()))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.TOOL_LIMIT));
        verifyNoInteractions(booking);
        assertThat(output.getAll()).doesNotContain("Conversion from JSON failed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "{\"extra\":1}", "{\"adults\":\"2\"}",
            "{\"adults\":1,\"adults\":2}", "{} {}", "{\"maxPricePerNight\":1e100}"})
    void rejectsArgumentsOutsideTheDeclaredToolContract(String arguments) throws IOException {
        var callback = tool(executor(6).newSession(), "searchAvailableRooms");
        assertThat(result(callback, arguments).path("status").asText()).isEqualTo("INVALID_INPUT");
        verifyNoInteractions(booking);
    }

    @Test
    void rejectsOverlongArgumentsAndSharesTheLimitWithBackendSearch() throws IOException {
        var session = executor(1).newSession();
        var tool = tool(session, "searchAvailableRooms");
        assertThat(result(tool, " ".repeat(4097)).path("status").asText()).isEqualTo("INVALID_INPUT");
        var criteria = new RoomSearchRequest(arrival, departure, 2, 0, null, null, null);
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> session.searchWithMemory(criteria))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.TOOL_LIMIT));
        verifyNoInteractions(booking);
    }

    @Test
    void missingDatesAndInvalidViewAreReportedAsInputErrors() throws IOException {
        var callback = tool(executor(6).newSession(), "searchAvailableRooms");

        assertThat(result(callback, "{}").path("status").asText()).isEqualTo("INVALID_INPUT");
        String invalidView = validSearch().replace("}", ",\"viewType\":\"SPACE\"}");
        assertThat(result(callback, invalidView).path("status").asText()).isEqualTo("INVALID_INPUT");
        verifyNoInteractions(booking);
    }

    @Test
    void isolatesSessionsAndClearsOldCardsWhenTheNextSearchFails() throws IOException {
        when(booking.checkAvailability(arrival, departure, null)).thenReturn(List.of(
                RoomAvailabilityResponse.builder().roomTypeId("type-1").roomTypeName("Deluxe")
                        .basePrice(new BigDecimal("1300000")).availableRoomsCount(1).maxOccupancy(3).build()));
        var service = executor(6);
        var first = service.newSession();
        var second = service.newSession();
        var firstSearch = tool(first, "searchAvailableRooms");

        assertThat(result(firstSearch, validSearch()).path("status").asText()).isEqualTo("SUCCESS");
        assertThat(first.lastSearch().data()).hasSize(1);
        assertThat(second.lastSearch()).isNull();

        when(booking.checkAvailability(arrival, departure, null)).thenThrow(new IllegalStateException("internal details"));
        var failed = result(firstSearch, validSearch());
        assertThat(failed.path("status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(failed.path("error").asText()).doesNotContain("internal details");
        assertThat(first.lastSearch().data()).isNull();
        assertThat(second.lastSearch()).isNull();
    }

    @Test
    void returnsEmptyOnlyForASuccessfulSearchWithoutRooms() throws IOException {
        when(booking.checkAvailability(arrival, departure, null)).thenReturn(List.of());
        var callback = tool(executor(6).newSession(), "searchAvailableRooms");
        var output = result(callback, validSearch());

        assertThat(output.path("status").asText()).isEqualTo("EMPTY");
        assertThat(output.path("data").isArray()).isTrue();
        assertThat(output.path("data").size()).isZero();
    }

    @Test
    void retainsTypedBudgetAndViewThroughTheActualSpringCallback() throws IOException {
        when(booking.checkAvailability(arrival, departure, null)).thenReturn(List.of());
        var session = executor(6).newSession();
        String filters = validSearch().replace("}", ",\"maxPricePerNight\":1300000.50,\"viewType\":\"OCEAN\",\"bed\":\"SINGLE\"}");

        assertThat(result(tool(session, "searchAvailableRooms"), filters).path("status").asText()).isEqualTo("EMPTY");
        assertThat(session.lastAppliedSearch().getMaxPricePerNight()).isEqualByComparingTo("1300000.50");
        assertThat(session.lastAppliedSearch().getViewType().name()).isEqualTo("OCEAN");
        assertThat(session.lastAppliedSearch().getBed().name()).isEqualTo("SINGLE");
    }

    @Test
    void readsTheConfiguredHotelHubPolicyWithinTheSameCallBudget() throws IOException {
        var session = executor(1).newSession();
        var result = result(tool(session, "getHotelPolicy"), "{}");
        assertThat(result.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(result.path("data").asText()).contains("HotelHub Resort & Spa");
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> tool(session, "getRoomCategories").call("{}"))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.TOOL_LIMIT));
    }

    @Test
    void springAiStopsAToolBatchAtTheSessionLimit() throws IOException {
        var session = executor(1).newSession();
        var options = GoogleGenAiChatOptions.builder().toolCallbacks(session.callbacks()).build();
        var prompt = new Prompt(new UserMessage("Giờ nhận và trả phòng?"), options);
        var modelAnswer = AssistantMessage.builder().content("").toolCalls(List.of(
                new AssistantMessage.ToolCall("call-1", "function", "getHotelPolicy", "{}"),
                new AssistantMessage.ToolCall("call-2", "function", "searchAvailableRooms", validSearch())))
                .build();
        var reply = new ChatResponse(List.of(new Generation(modelAnswer)));
        var manager = DefaultToolCallingManager.builder().build();

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> manager.executeToolCalls(prompt, reply))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.TOOL_LIMIT));
        verifyNoInteractions(booking);
    }

    private ToolExecutor executor(int maxCalls) throws IOException {
        var props = new AiProperties(2000, 12, 10, 15, Duration.ofSeconds(10), Duration.ofSeconds(2), 1, 1, maxCalls, false, 4000);
        return new ToolExecutor(new RoomSearchTool(booking, catalog), catalog,
                new HotelPolicyTool(new ClassPathResource("prompts/hotelhub-policies.txt")), props);
    }

    private ToolCallback tool(ToolExecutor.Session session, String name) {
        return Arrays.stream(session.callbacks()).filter(callback -> callback.getToolDefinition().name().equals(name))
                .findFirst().orElseThrow();
    }

    private JsonNode result(ToolCallback callback, String args) throws IOException {
        return mapper.readTree(callback.call(args));
    }

    private String validSearch() {
        return """
                {"checkInDate":"%s","checkOutDate":"%s","adults":2,"children":1}
                """.formatted(arrival, departure).strip();
    }
}
