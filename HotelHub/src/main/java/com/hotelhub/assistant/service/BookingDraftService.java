package com.hotelhub.assistant.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.domain.AssistantBookingDraft;
import com.hotelhub.assistant.dto.request.BookingDraftConfirmRequest;
import com.hotelhub.assistant.dto.request.BookingDraftRequest;
import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.assistant.dto.response.BookingDraftResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.repository.AssistantBookingDraftRepository;
import com.hotelhub.assistant.tool.RoomSearchTool;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.service.BookingPricing;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.exception.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BookingDraftService {
    private final RoomSearchTool search;
    private final AssistantBookingDraftRepository drafts;
    private final BookingService bookings;
    private final RedissonClient redis;
    private final ObjectMapper mapper;
    private final AiProperties properties;

    public BookingDraftResponse create(String owner, String idempotencyKey, BookingDraftRequest request) {
        if (request == null || request.getRoomTypeId() == null || request.getRoomTypeId().isBlank()
                || request.getRoomTypeId().length() > 128) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH);
        }
        String id = draftId(owner, idempotencyKey);
        String type = request.getRoomTypeId().strip();
        var existing = drafts.findByIdAndOwnerId(id, owner);
        if (existing.isPresent()) {
            return replayCreate(existing.get(), type, request);
        }
        var criteria = new RoomSearchRequest(request.getCheckInDate(), request.getCheckOutDate(), request.getAdults(),
                request.getChildren(), null, null, null);
        var room = search.findExact(criteria, type);
        if (room.isEmpty()) {
            // A concurrent retry may have already created and confirmed this draft.
            return drafts.findByIdAndOwnerId(id, owner).map(draft -> replayCreate(draft, type, request))
                    .orElseThrow(() -> new BusinessException(AssistantErrorCode.ROOM_UNAVAILABLE));
        }
        var selected = room.orElseThrow();
        drafts.insertIfAbsent(id, owner, selected.getRoomTypeId(), selected.getName(), request.getCheckInDate(),
                request.getCheckOutDate(), request.getAdults(), request.getChildren(), selected.getBasePricePerNight(),
                Instant.now().plus(properties.draftTtlMinutes(), ChronoUnit.MINUTES));
        return replayCreate(loadOwned(owner, id), type, request);
    }

    public BookingDraftResponse get(String owner, String id) {
        var draft = loadOwned(owner, id);
        if (draft.getBookingId() == null) draft.requireOpen();
        return response(draft);
    }

    public BookingDetailResponse confirm(String owner, String id, BookingDraftConfirmRequest request) {
        var draft = loadOwned(owner, id);
        if (request == null || !request.isConfirmed() || request.getBooking() == null
                || request.getBooking().getPaymentMethod() == null || request.getExpectedTotal() == null
                || request.getExpectedTotal().signum() < 0) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        }
        var booking = request.getBooking();
        draft.requireMatchingStay(booking.getCheckInDate(), booking.getCheckOutDate(), booking.getItems());
        if (draft.getBookingId() != null) return bookings.getMyBookingById(owner, draft.getBookingId());
        return bookings.confirmGuestBooking(owner, booking, draft.getId(), request.getExpectedTotal());
    }

    private BookingDraftResponse replayCreate(AssistantBookingDraft draft, String type, BookingDraftRequest request) {
        if (!draft.matches(type, request.getCheckInDate(), request.getCheckOutDate(), request.getAdults(),
                request.getChildren())) {
            throw new BusinessException(AssistantErrorCode.DRAFT_SELECTION_CHANGED);
        }
        if (draft.getBookingId() == null) draft.requireOpen();
        return response(draft);
    }

    private AssistantBookingDraft loadOwned(String owner, String id) {
        String canonical = parseUuid(id, AssistantErrorCode.DRAFT_NOT_FOUND);
        return drafts.findByIdAndOwnerId(canonical, owner).orElseGet(() -> importLegacy(owner, canonical));
    }

    private AssistantBookingDraft importLegacy(String owner, String id) {
        // Older drafts live in owner-scoped Redis keys for the remainder of their original TTL.
        BookingDraftResponse legacy;
        try {
            String raw = redis.<String>getBucket("hotelhub:assistant:draft:" + owner + ":" + id, StringCodec.INSTANCE).get();
            if (raw == null) throw new BusinessException(AssistantErrorCode.DRAFT_NOT_FOUND);
            legacy = mapper.readValue(raw, BookingDraftResponse.class);
        } catch (BusinessException e) {
            throw e;
        } catch (JsonProcessingException | RuntimeException e) {
            throw new BusinessException(AssistantErrorCode.STORAGE_UNAVAILABLE, e);
        }
        if (!id.equals(legacy.getDraftId()) || !legacy.getExpiresAt().isAfter(Instant.now())) {
            throw new BusinessException(AssistantErrorCode.DRAFT_NOT_FOUND);
        }
        drafts.insertIfAbsent(id, owner, legacy.getRoomTypeId(), legacy.getRoomTypeName(), legacy.getCheckInDate(),
                legacy.getCheckOutDate(), legacy.getAdults(), legacy.getChildren(), legacy.getBasePricePerNight(),
                legacy.getExpiresAt());
        return drafts.findByIdAndOwnerId(id, owner)
                .orElseThrow(() -> new BusinessException(AssistantErrorCode.DRAFT_NOT_FOUND));
    }

    private BookingDraftResponse response(AssistantBookingDraft draft) {
        long nights = ChronoUnit.DAYS.between(draft.getCheckInDate(), draft.getCheckOutDate());
        var total = BookingPricing.roomSubtotal(draft.getBasePricePerNight(), nights);
        return new BookingDraftResponse(draft.getId(), draft.getRoomTypeId(), draft.getRoomTypeName(),
                draft.getCheckInDate(), draft.getCheckOutDate(), draft.getAdults(), draft.getChildren(), 1,
                draft.getBasePricePerNight(), total, draft.getExpiresAt(),
                "Bản nháp chưa giữ phòng. HotelHub kiểm tra lại giá và phòng trống khi bạn xác nhận.",
                BookingPricing.standardDeposit(total), draft.getBookingId());
    }

    private static String draftId(String owner, String key) {
        if (key == null) return UUID.randomUUID().toString();
        String normalized = parseUuid(key, AssistantErrorCode.INVALID_IDEMPOTENCY_KEY);
        return UUID.nameUUIDFromBytes(("assistant-draft:" + owner + ":" + normalized)
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String parseUuid(String value, AssistantErrorCode code) {
        try {
            if (value == null || value.length() != 36) throw new IllegalArgumentException();
            return UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new BusinessException(code);
        }
    }
}
