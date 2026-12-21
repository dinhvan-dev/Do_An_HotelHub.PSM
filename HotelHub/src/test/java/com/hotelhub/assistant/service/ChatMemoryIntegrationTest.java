package com.hotelhub.assistant.service;

import com.hotelhub.assistant.client.AiClient;
import com.hotelhub.assistant.domain.ChatMissingField;
import com.hotelhub.assistant.domain.MessageRole;
import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.dto.request.ChatRequest;
import com.hotelhub.assistant.dto.response.ConversationSummary;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.repository.ChatMessageRepository;
import com.hotelhub.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {"hotelhub.assistant.history-limit=4", "hotelhub.assistant.history-max-chars=400"})
class ChatMemoryIntegrationTest {
    @Autowired AssistantService assistant;
    @Autowired ChatMemoryService memory;
    @Autowired ChatMessageRepository messages;
    @MockitoBean AiClient ai;
    private final List<String> owners = new ArrayList<>();

    @AfterEach
    void removeOnlyTestConversations() {
        for (String owner : owners) {
            memory.list(owner, 0).forEach(conversation -> memory.delete(owner, conversation.getId()));
        }
    }

    @Test
    void guidesTheGuestThroughReversedDatesAndCompletesTheSearchWithoutGemini() {
        String owner = newOwner();
        var checkIn = ChatMemoryService.today().plusDays(7);
        var checkOut = checkIn.plusDays(2);
        var format = DateTimeFormatter.ofPattern("d/M/uuuu");
        String id = assistant.chat(owner, new ChatRequest(null, "Xin chào!")).getConversationId();
        var partial = assistant.chat(owner, new ChatRequest(id,
                "Tôi muốn tìm phòng cho 2 người lớn, không có trẻ em, trả ngày " + format.format(checkOut) + "."));
        assertThat(partial.getMissingFields()).containsExactly(ChatMissingField.CHECK_IN_DATE);
        var remembered = memory.context(owner, id).search();

        var error = assistant.chat(owner, new ChatRequest(id, "Nhận ngày %s, trả ngày %s, 2 người lớn, không có trẻ em."
                .formatted(format.format(checkOut), format.format(checkIn))));

        assertThat(error.getMessage()).contains("Ngày trả phòng phải sau ngày nhận phòng");
        assertThat(error.getRooms()).isEmpty();
        assertThat(memory.context(owner, id).search()).isEqualTo(remembered);

        var corrected = assistant.chat(owner, new ChatRequest(id, "Ngày nhận phòng là " + format.format(checkIn) + "."));

        assertThat(corrected.getConversationId()).isEqualTo(id);
        assertThat(corrected.getMissingFields()).isEmpty();
        assertThat(corrected.getMessage()).containsAnyOf("lựa chọn phù hợp", "Chưa tìm thấy loại phòng phù hợp");
        assertThat(memory.context(owner, id).search()).isEqualTo(
                new RoomSearchMemory(checkIn, checkOut, 2, 0, null, null, null, null));
        assertThat(memory.history(owner, id, 0)).hasSize(8);
        verifyNoInteractions(ai);
    }

    @Test
    void remembersDatesGuestsAndBudgetAfterOldMessagesLeaveTheModelWindow() {
        String owner = newOwner();
        var checkIn = ChatMemoryService.today().plusDays(14);
        var checkOut = checkIn.plusDays(2);
        String dates = "Tìm phòng từ ngày " + checkIn + " đến ngày " + checkOut + ", ngân sách 900000.";
        stub(dates, """
                {"intent":"SEARCH_ROOM","missingFields":["ADULTS","CHILDREN"],
                "searchUpdate":{"checkInDate":"%s","checkOutDate":"%s","maxPricePerNight":900000}}
                """.formatted(checkIn, checkOut));
        var first = assistant.chat(owner, new ChatRequest(null, dates));
        String id = first.getConversationId();
        assertThat(first.getMissingFields()).containsExactly(ChatMissingField.ADULTS, ChatMissingField.CHILDREN);

        String guests = "Hai người lớn, không có trẻ em.";
        when(ai.chat(anyString(), anyList(), eq(guests), any())).thenAnswer(invocation -> {
            assertThat((String) invocation.getArgument(0)).contains(checkIn.toString(), checkOut.toString());
            return """
                    {"intent":"SEARCH_ROOM","missingFields":[],"searchUpdate":{"adults":2,"children":0}}
                    """;
        });
        var second = assistant.chat(owner, new ChatRequest(id, guests));
        assertThat(second.getConversationId()).isEqualTo(id);
        assertThat(second.getMissingFields()).isEmpty();
        assertThat(memory.context(owner, id).search().maxPricePerNight()).isEqualByComparingTo("900000");

        stub("Cảm ơn", "{\"intent\":\"GENERAL_CHAT\",\"missingFields\":[]}");
        assistant.chat(owner, new ChatRequest(id, "Cảm ơn"));
        assertThat(memory.context(owner, id).history()).extracting(Message::getText).doesNotContain(dates);

        var newCheckOut = checkOut.plusDays(1);
        String change = "Đổi ngày trả phòng sang " + newCheckOut;
        when(ai.chat(anyString(), anyList(), eq(change), any())).thenAnswer(invocation -> {
            assertThat((String) invocation.getArgument(0)).contains(checkIn.toString(), "\"adults\":2");
            return """
                    {"intent":"SEARCH_ROOM","missingFields":[],"searchUpdate":{"checkOutDate":"%s","clearBudget":true}}
                    """.formatted(newCheckOut);
        });
        assistant.chat(owner, new ChatRequest(id, change));
        var stored = memory.context(owner, id).search();
        assertThat(stored.checkInDate()).isEqualTo(checkIn);
        assertThat(stored.checkOutDate()).isEqualTo(newCheckOut);
        assertThat(stored.adults()).isEqualTo(2);
        assertThat(stored.children()).isZero();
        assertThat(stored.maxPricePerNight()).isNull();
        assertThat(memory.history(owner, id, 0)).hasSize(8);

        stub("Tìm lại từ đầu", """
                {"intent":"SEARCH_ROOM","missingFields":["CHECK_IN_DATE","CHECK_OUT_DATE","ADULTS","CHILDREN"],
                "searchUpdate":{"reset":true}}
                """);
        var reset = assistant.chat(owner, new ChatRequest(id, "Tìm lại từ đầu"));
        assertThat(reset.getMissingFields()).hasSize(4);
        assertThat(memory.context(owner, id).search()).isEqualTo(RoomSearchMemory.EMPTY);
    }

    @Test
    void limitsOnlyModelInputAndKeepsChronologicalPairsAndFullHistory() {
        String owner = newOwner();
        String firstQuestion = "Câu hỏi cũ " + "ế".repeat(1000);
        String newestQuestion = "Câu hỏi mới " + "😀".repeat(500);
        String id = memory.saveTurn(owner, null, null, firstQuestion, "Phản hồi cũ", RoomSearchMemory.EMPTY);
        memory.saveTurn(owner, id, memory.context(owner, id).latestMessageId(),
                newestQuestion, "Phản hồi mới " + "à".repeat(1000), RoomSearchMemory.EMPTY);

        var context = memory.context(owner, id);
        assertThat(context.history()).hasSize(2);
        assertThat(context.history().get(0).getText()).startsWith("Câu hỏi mới").endsWith("…");
        assertThat(context.history().get(1).getText()).startsWith("Phản hồi mới").endsWith("…");
        assertThat(context.history().stream().mapToInt(message -> message.getText().length()).sum()).isLessThanOrEqualTo(400);
        assertThat(memory.history(owner, id, 0)).hasSize(4).anySatisfy(message -> {
            assertThat(message.getRole()).isEqualTo(MessageRole.USER);
            assertThat(message.getContent()).isEqualTo(newestQuestion);
        });
    }

    @Test
    void rejectsCrossOwnerReadChatAndDeleteBeforeCallingGemini() {
        String owner = newOwner();
        String other = newOwner();
        String id = memory.saveTurn(owner, null, null, "Hội thoại riêng", "Phản hồi riêng", RoomSearchMemory.EMPTY);

        assertError(AssistantErrorCode.CONVERSATION_NOT_FOUND, () -> memory.history(other, id, 0));
        assertError(AssistantErrorCode.CONVERSATION_NOT_FOUND, () -> assistant.chat(other, new ChatRequest(id, "Tiếp tục")));
        assertError(AssistantErrorCode.CONVERSATION_NOT_FOUND, () -> assistant.deleteConversation(other, id));
        assertThat(memory.list(other, 0)).isEmpty();
        assertThat(memory.history(owner, id, 0)).hasSize(2);
        verifyNoInteractions(ai);
    }

    @Test
    void separatesConcurrentOwnersAndRejectsAnotherWriteToAnInFlightConversation() throws Exception {
        String left = newOwner();
        String right = newOwner();
        String leftId = memory.saveTurn(left, null, null, "Dữ liệu A", "Trợ lý A",
                new RoomSearchMemory(null, null, null, null, new BigDecimal("517001"), null, null, null));
        String rightId = memory.saveTurn(right, null, null, "Dữ liệu B", "Trợ lý B",
                new RoomSearchMemory(null, null, null, null, new BigDecimal("829001"), null, null, null));
        var bothEntered = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        when(ai.chat(anyString(), anyList(), anyString(), any())).thenAnswer(invocation -> {
            boolean isLeft = "Tiếp tục A".equals(invocation.getArgument(2));
            String own = isLeft ? "A" : "B";
            String other = isLeft ? "B" : "A";
            List<Message> history = invocation.getArgument(1);
            assertThat(history).extracting(Message::getText)
                    .containsExactly("Dữ liệu " + own, "Trợ lý " + own).doesNotContain("Dữ liệu " + other);
            String prompt = invocation.getArgument(0);
            assertThat(prompt).contains(isLeft ? "517001" : "829001").doesNotContain(isLeft ? "829001" : "517001");
            bothEntered.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return "{\"intent\":\"GENERAL_CHAT\",\"missingFields\":[]}";
        });
        clearInvocations(ai);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var a = workers.submit(() -> assistant.chat(left, new ChatRequest(leftId, "Tiếp tục A")));
            var b = workers.submit(() -> assistant.chat(right, new ChatRequest(rightId, "Tiếp tục B")));
            try {
                assertThat(bothEntered.await(10, TimeUnit.SECONDS)).isTrue();
                assertError(AssistantErrorCode.CONVERSATION_BUSY,
                        () -> assistant.chat(left, new ChatRequest(leftId, "Gửi trùng")));
                assertError(AssistantErrorCode.CONVERSATION_BUSY, () -> assistant.deleteConversation(right, rightId));
            } finally {
                release.countDown();
            }
            assertThat(a.get(10, TimeUnit.SECONDS).getConversationId()).isEqualTo(leftId);
            assertThat(b.get(10, TimeUnit.SECONDS).getConversationId()).isEqualTo(rightId);
        }
        assertThat(memory.list(left, 0)).extracting(ConversationSummary::getId).containsExactly(leftId);
        assertThat(memory.list(right, 0)).extracting(ConversationSummary::getId).containsExactly(rightId);
        assertThat(memory.history(left, leftId, 0)).hasSize(4);
        assertThat(memory.history(right, rightId, 0)).hasSize(4);
    }

    @Test
    void completesDatesAndChildCountInSeparateMessages() {
        String owner = newOwner();
        var date = ChatMemoryService.today().plusDays(8);
        var format = DateTimeFormatter.ofPattern("d/M/uuuu");
        var first = assistant.chat(owner, new ChatRequest(null, "Tìm phòng cho 2 người lớn"));
        String id = first.getConversationId();
        assistant.chat(owner, new ChatRequest(id, "Trả phòng ngày " + format.format(date)));
        var next = assistant.chat(owner, new ChatRequest(id, format.format(date.minusDays(2))));
        assertThat(next.getMissingFields()).containsExactly(ChatMissingField.CHILDREN);
        assistant.chat(owner, new ChatRequest(id, "0"));
        var state = memory.context(owner, id).search();
        assertThat(state.checkInDate()).isEqualTo(date.minusDays(2));
        assertThat(state.checkOutDate()).isEqualTo(date);
        assertThat(state.children()).isZero();
        verifyNoInteractions(ai);
    }

    @Test
    void savesBedAndViewAcrossTurnsAndClearsOnlyTheRequestedFilter() {
        var owner = newOwner();
        var first = assistant.chat(owner, new ChatRequest(null, "Cho mình phòng có giường đôi hướng biển"));
        String id = first.getConversationId();
        assistant.chat(owner, new ChatRequest(id, "Ngày mai ở 3 ngày 2 đêm"));
        var state = memory.context(owner, id).search();
        assertThat(state.bed().name()).isEqualTo("DOUBLE");
        assertThat(state.checkOutDate()).isEqualTo(ChatMemoryService.today().plusDays(3));
        assistant.chat(owner, new ChatRequest(id, "Mọi loại giường"));
        var changed = memory.context(owner, id).search();
        assertThat(changed.bed()).isNull();
        assertThat(changed.viewType().name()).isEqualTo("OCEAN");
        assertThat(changed.checkInDate()).isEqualTo(state.checkInDate());
        verifyNoInteractions(ai);
    }

    @Test
    void canContinueLocallyAfterProviderTimeout() {
        String owner = newOwner();
        when(ai.chat(anyString(), anyList(), anyString(), any()))
                .thenThrow(new BusinessException(AssistantErrorCode.AI_TIMEOUT));
        var answer = assistant.chat(owner, new ChatRequest(null, "Tin đầu"));
        assertThat(answer.getSuggestedQuestions()).contains("Tìm phòng cho 2 người lớn");
        assertThat(answer.getActions()).isEmpty();
        String id = answer.getConversationId();
        assistant.chat(owner, new ChatRequest(id, "Tìm phòng cho 2 người lớn"));
        assertThat(memory.context(owner, id).search().adults()).isEqualTo(2);
        assertThat(memory.history(owner, id, 0)).hasSize(4);
    }

    @Test
    void leavesNoEmptyConversationAfterAFailedFirstTurn() {
        String owner = newOwner();
        when(ai.chat(anyString(), anyList(), anyString(), any()))
                .thenThrow(new BusinessException(AssistantErrorCode.STORAGE_UNAVAILABLE));

        assertError(AssistantErrorCode.STORAGE_UNAVAILABLE, () -> assistant.chat(owner, new ChatRequest(null, "Tin đầu")));
        assertThat(memory.list(owner, 0)).isEmpty();
    }

    @Test
    void rejectsAStaleWriteEvenWhenTheRedisLockIsBypassed() {
        String owner = newOwner();
        String id = memory.saveTurn(owner, null, null, "Lượt đầu", "Phản hồi đầu", RoomSearchMemory.EMPTY);
        Long oldMessage = memory.context(owner, id).latestMessageId();
        memory.saveTurn(owner, id, oldMessage, "Lượt mới", "Phản hồi mới", RoomSearchMemory.EMPTY);

        assertError(AssistantErrorCode.CONVERSATION_BUSY,
                () -> memory.saveTurn(owner, id, oldMessage, "Lượt cũ", "Phản hồi cũ", RoomSearchMemory.EMPTY));
        assertThat(memory.history(owner, id, 0)).hasSize(4);
    }

    @Test
    void keepsLegacyMessagesAndExcludesTheOldPriceSnapshotFromModelInput() {
        String owner = newOwner();
        String id = memory.saveTurn(owner, null, null, "Tìm phòng", "Đã tra cứu", RoomSearchMemory.EMPTY);
        var legacyReply = messages.findFirstByConversation_IdAndConversation_OwnerIdOrderByIdDesc(id, owner).orElseThrow();
        legacyReply.setRoomContext("legacy-room-id | giá cơ bản 229000");
        messages.saveAndFlush(legacyReply);

        var context = memory.context(owner, id);
        assertThat(context.search()).isEqualTo(RoomSearchMemory.EMPTY);
        assertThat(context.history()).extracting(Message::getText).containsExactly("Tìm phòng", "Đã tra cứu");
        assertThat(memory.history(owner, id, 0)).hasSize(2);
    }

    @Test
    void filtersPrivateValuesInCurrentAndHistoricalModelInputs() {
        String owner = newOwner();
        String email = "booker@example.test";
        String number = "0901234567";
        String id = memory.saveTurn(owner, null, null, "Liên hệ " + email, "Bạn muốn tìm phòng nào?", RoomSearchMemory.EMPTY);
        when(ai.chat(anyString(), anyList(), anyString(), any())).thenAnswer(invocation -> {
            List<Message> history = invocation.getArgument(1);
            String current = invocation.getArgument(2);
            assertThat(history).extracting(Message::getText).allSatisfy(text -> assertThat(text).doesNotContain(email));
            assertThat(current).contains("2 người lớn", "[ẩn]").doesNotContain(number);
            return "{\"intent\":\"GENERAL_CHAT\",\"missingFields\":[]}";
        });

        assistant.chat(owner, new ChatRequest(id, "2 người lớn, số điện thoại " + number));

        assertThat(memory.history(owner, id, 0)).extracting(message -> message.getContent())
                .contains("Liên hệ " + email, "2 người lớn, số điện thoại " + number);
    }

    private void stub(String message, String payload) {
        when(ai.chat(anyString(), anyList(), eq(message), any())).thenReturn(payload);
    }

    private String newOwner() {
        String id = "assistant-test-" + UUID.randomUUID();
        owners.add(id);
        return id;
    }

    private static void assertError(AssistantErrorCode expected, Runnable action) {
        var error = catchThrowableOfType(action::run, BusinessException.class);
        assertThat(error).isNotNull();
        assertThat(error.getErrorCode()).isEqualTo(expected);
    }
}
