package com.hotelhub.assistant.controller;

import com.hotelhub.assistant.dto.request.BookingDraftConfirmRequest;
import com.hotelhub.assistant.dto.request.BookingDraftRequest;
import com.hotelhub.assistant.dto.request.ChatRequest;
import com.hotelhub.assistant.dto.response.BookingDraftResponse;
import com.hotelhub.assistant.dto.response.ChatResponse;
import com.hotelhub.assistant.dto.response.ConversationSummary;
import com.hotelhub.assistant.dto.response.MessageSummary;
import com.hotelhub.assistant.service.AssistantService;
import com.hotelhub.assistant.service.BookingDraftService;
import com.hotelhub.assistant.service.ChatMemoryService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.common.exception.CommonErrorCode;
import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.security.domain.CustomUserDetails;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/assistant")
@PreAuthorize("hasRole('GUEST')")
public class AssistantController {
    private final AssistantService assistant;
    private final ChatMemoryService memory;
    private final BookingDraftService drafts;
    public AssistantController(AssistantService assistant,ChatMemoryService memory,BookingDraftService drafts) {
        this.assistant=assistant; this.memory=memory; this.drafts=drafts;
    }
    private String owner(CustomUserDetails principal) {
        if(principal==null || principal.getId()==null)
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED);
        return principal.getId();
    }
    @PostMapping("/chat")
    public ApiResponse<ChatResponse> chat(@AuthenticationPrincipal CustomUserDetails principal, @RequestBody ChatRequest request) {
        return ApiResponse.success(assistant.chat(owner(principal),request));
    }
    @GetMapping("/conversations")
    public ApiResponse<List<ConversationSummary>> conversations(
            @AuthenticationPrincipal CustomUserDetails principal, @RequestParam(defaultValue="0") int page) {
        return ApiResponse.success(memory.list(owner(principal),page));
    }
    @GetMapping("/conversations/{id}/messages")
    public ApiResponse<List<MessageSummary>> messages(@AuthenticationPrincipal CustomUserDetails principal,
                                                     @PathVariable String id, @RequestParam(defaultValue="0") int page) {
        return ApiResponse.success(memory.history(owner(principal),id,page));
    }
    @DeleteMapping("/conversations/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal CustomUserDetails principal,@PathVariable String id) {
        assistant.deleteConversation(owner(principal),id);
        return ApiResponse.ok();
    }
    @PostMapping("/booking-drafts")
    public ApiResponse<BookingDraftResponse> draft(@AuthenticationPrincipal CustomUserDetails principal,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody BookingDraftRequest request) {
        String owner=owner(principal);
        assistant.checkRate(owner);
        return ApiResponse.success(drafts.create(owner, idempotencyKey, request));
    }
    @GetMapping("/booking-drafts/{id}")
    public ApiResponse<BookingDraftResponse> draft(@AuthenticationPrincipal CustomUserDetails principal,@PathVariable String id) {
        return ApiResponse.success(drafts.get(owner(principal),id));
    }

    @PostMapping("/booking-drafts/{id}/confirm")
    public ApiResponse<BookingDetailResponse> confirmDraft(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String id, @Valid @RequestBody BookingDraftConfirmRequest request) {
        String owner = owner(principal);
        assistant.checkRate(owner);
        return ApiResponse.success(drafts.confirm(owner, id, request));
    }
}
