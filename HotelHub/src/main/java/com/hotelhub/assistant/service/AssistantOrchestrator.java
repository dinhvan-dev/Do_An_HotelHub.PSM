package com.hotelhub.assistant.service;

import com.hotelhub.assistant.client.AiClient;
import com.hotelhub.assistant.config.AssistantPromptProvider;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.ChatMissingField;
import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.dto.response.AiStructuredResponse;
import com.hotelhub.assistant.dto.response.ChatResponse;
import com.hotelhub.assistant.dto.response.RoomSearchUpdate;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.tool.RoomDetailTool;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class AssistantOrchestrator {
    private final AiClient ai;
    private final ChatMemoryService memory;
    private final ToolExecutor tools;
    private final AssistantPromptProvider prompts;
    private final AiResponseValidator validator;
    private final AssistantResponseAssembler assembler;

    public AssistantOrchestrator(AiClient ai, ChatMemoryService memory, ToolExecutor tools,
                                 AssistantPromptProvider prompts, AiResponseValidator validator,
                                 AssistantResponseAssembler assembler) {
        this.ai = ai;
        this.memory = memory;
        this.tools = tools;
        this.prompts = prompts;
        this.validator = validator;
        this.assembler = assembler;
    }

    public ChatResponse run(String owner, String conversationId, String message) {
        var context = memory.context(owner, conversationId);
        var session = tools.newSession();
        Optional<AiStructuredResponse> shortcut;
        try {
            shortcut = AssistantShortcuts.resolve(message, context.search(), session);
        } catch (BusinessException error) {
            if (error.getErrorCode() != AssistantErrorCode.INVALID_SEARCH) {
                throw error;
            }
            var clarification = new ChatResponse(conversationId, error.getMessage(), ChatIntent.SEARCH_ROOM,
                    List.of(), List.of(), List.of(), List.of());
            return saveResponse(owner, conversationId, message, context, context.search(), clarification);
        }
        var model = shortcut;
        if (shortcut.isEmpty()) {
            String systemPrompt = prompts.currentSystemPrompt() + memory.describe(context.search());
            try {
                model = validator.validate(ai.chat(systemPrompt, context.history(), AssistantTextPrivacy.redact(message), session));
            } catch (BusinessException failure) {
                var code = failure.getErrorCode();
                if (Thread.currentThread().isInterrupted() || (code != AssistantErrorCode.AI_TIMEOUT
                        && code != AssistantErrorCode.AI_BUSY && code != AssistantErrorCode.AI_UNAVAILABLE
                        && code != AssistantErrorCode.AI_DAILY_QUOTA)) throw failure;
                // A cancelled provider task may still be finishing. Never replay its tools or merge partial criteria.
                var response = assembler.offline(conversationId, context.search());
                return saveResponse(owner, conversationId, message, context, context.search(), response);
            }
        }
        var applied = session.lastAppliedSearch();
        var observed = applied == null ? RoomSearchMemory.EMPTY : RoomSearchMemory.from(applied, null);
        var update = model.map(AiStructuredResponse::getSearchUpdate).orElse(null);
        var state = context.search();
        if (update != null) {
            state = merge(state, observed, model.orElseThrow(), update, session);
        } else if (applied != null) {
            state = new RoomSearchMemory(observed.checkInDate(), observed.checkOutDate(), observed.adults(), observed.children(),
                    inherited(false, observed.maxPricePerNight(), state.maxPricePerNight()),
                    inherited(false, observed.roomCategoryId(), state.roomCategoryId()),
                    inherited(false, observed.viewType(), state.viewType()), state.selectedRoomTypeId(),
                    inherited(false, observed.bed(), state.bed()));
        }
        var missing = state.missingFields();
        boolean searchRequested = applied != null || model.filter(value -> value.getIntent() == ChatIntent.SEARCH_ROOM
                && (update != null || value.getMissingFields().isEmpty())).isPresent();
        if (searchRequested && missing.isEmpty()
                && !RoomSearchMemory.from(state.toRequest(), null).equals(observed)
                && (update != null || applied != null || session.lastSearch() == null)) {
            session.searchWithMemory(state.toRequest());
        }
        if (model.isPresent() && model.get().getIntent() == ChatIntent.SEARCH_ROOM) {
            if (update != null) {
                model = Optional.of(new AiStructuredResponse(ChatIntent.SEARCH_ROOM, missing, update));
            }
        }
        return saveResponse(owner, conversationId, message, context, state, withFilters(assembler.assemble(conversationId, model, session), state));
    }

    private ChatResponse withFilters(ChatResponse reply, RoomSearchMemory state) {
        if (reply.getIntent() == ChatIntent.SEARCH_ROOM && reply.getMissingFields().isEmpty()
                && state.missingFields().isEmpty()) {
            var suggestions = new java.util.ArrayList<String>();
            if (state.maxPricePerNight() != null) suggestions.add("Bỏ giới hạn giá");
            if (state.viewType() != null) suggestions.add("Mọi hướng phòng");
            if (state.bed() != null) suggestions.add("Mọi loại giường");
            if (state.roomCategoryId() != null) suggestions.add("Mọi hạng phòng");
            suggestions.add("Tìm lại từ đầu");
            reply.setSuggestedQuestions(suggestions);
        }
        return reply;
    }

    private ChatResponse saveResponse(String owner, String conversationId, String message, ChatMemoryService.Context context,
                                      RoomSearchMemory state, ChatResponse response) {
        response.setConversationId(memory.saveTurn(owner, conversationId, context.latestMessageId(), message,
                response.getMessage(), state));
        return response;
    }

    private RoomSearchMemory merge(RoomSearchMemory previous, RoomSearchMemory observed, AiStructuredResponse model,
                                   RoomSearchUpdate update, ToolExecutor.Session session) {
        var base = update.isReset() ? RoomSearchMemory.EMPTY : previous;
        var tool = update.isReset() ? RoomSearchMemory.EMPTY : observed;
        var missing = model.getMissingFields();
        var cleared = update.getClearFields();
        String category = verifiedCategory(update.getRoomCategoryId(), observed, session)
                ? update.getRoomCategoryId()
                : inherited(update.isClearCategory(), base.roomCategoryId(), tool.roomCategoryId());
        String selection = verifiedSelection(update.getSelectedRoomTypeId(), session)
                ? update.getSelectedRoomTypeId() : inherited(update.isClearSelection(), base.selectedRoomTypeId(), null);
        return new RoomSearchMemory(
                choose(update.getCheckInDate(), cleared, missing, ChatMissingField.CHECK_IN_DATE, base.checkInDate(), tool.checkInDate()),
                choose(update.getCheckOutDate(), cleared, missing, ChatMissingField.CHECK_OUT_DATE, base.checkOutDate(), tool.checkOutDate()),
                choose(update.getAdults(), cleared, missing, ChatMissingField.ADULTS, base.adults(), tool.adults()),
                choose(update.getChildren(), cleared, missing, ChatMissingField.CHILDREN, base.children(), tool.children()),
                update.getMaxPricePerNight() != null ? update.getMaxPricePerNight()
                        : inherited(update.isClearBudget(), base.maxPricePerNight(), tool.maxPricePerNight()),
                category, update.getViewType() != null ? update.getViewType()
                        : inherited(update.isClearView(), base.viewType(), tool.viewType()), selection,
                update.getBed() != null ? update.getBed() : inherited(update.isClearBed(), base.bed(), tool.bed()))
                .withoutExpiredDates(ChatMemoryService.today());
    }

    private static <T> T choose(T update, List<ChatMissingField> cleared, List<ChatMissingField> missing,
                                ChatMissingField field, T previous, T tool) {
        return update != null ? update : inherited(cleared.contains(field), previous, missing.contains(field) ? null : tool);
    }

    private static <T> T inherited(boolean clear, T previous, T tool) {
        if (clear) return null;
        return previous != null ? previous : tool;
    }

    private boolean verifiedCategory(String id, RoomSearchMemory observed, ToolExecutor.Session session) {
        if (id == null) return false;
        if (id.equals(observed.roomCategoryId())) return true;
        var lookup = session.lastLookup();
        return lookup != null && lookup.result().status() == ToolExecutor.Status.SUCCESS
                && lookup.result().data() instanceof RoomDetailTool.CatalogPage<?> page
                && page.items().stream().anyMatch(item -> item instanceof RoomCategoryResponse category
                        && id.equals(category.categoryId()));
    }

    private boolean verifiedSelection(String id, ToolExecutor.Session session) {
        if (id == null) return false;
        var search = session.lastSearch();
        if (search != null && search.status() == ToolExecutor.Status.SUCCESS
                && search.data().stream().anyMatch(room -> id.equals(room.getRoomTypeId()))) return true;
        var lookup = session.lastLookup();
        return lookup != null && lookup.result().status() == ToolExecutor.Status.SUCCESS
                && lookup.result().data() instanceof RoomTypeResponse room && id.equals(room.roomTypeId());
    }
}
