package com.hotelhub.assistant.service;

import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.dto.response.AiStructuredResponse;
import com.hotelhub.assistant.dto.response.RoomSearchUpdate;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.common.exception.BusinessException;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Only handle complete, unambiguous prompts. Leave free-form and compound requests to Gemini. */
final class AssistantShortcuts {
    private static final Pattern ADULTS = Pattern.compile("tìm phòng cho ([1-9]|10) người lớn");
    private static final Pattern STAY = Pattern.compile(
            "(\\d{1,2}/\\d{1,2}/\\d{4})\\s*[-–]\\s*(\\d{1,2}/\\d{1,2}/\\d{4}),? ([0-6]) trẻ em");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d/M/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private AssistantShortcuts() {}

    static String stayExample(LocalDate checkIn) {
        return DATE.format(checkIn) + " - " + DATE.format(checkIn.plusDays(1)) + ", 0 trẻ em";
    }

    static Optional<AiStructuredResponse> resolve(String message, RoomSearchMemory state, ToolExecutor.Session session) {
        String text = message.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceFirst("[?!.]+$", "").strip();
        var lookup = switch (text) {
            case "resort có những hạng phòng nào", "hotelhub có những hạng phòng nào", "có những hạng phòng nào",
                    "xem hạng phòng" -> ToolExecutor.QuickLookup.ROOM_CATEGORIES;
            case "resort có những loại phòng nào", "hotelhub có những loại phòng nào", "có những loại phòng nào",
                    "cho tôi xem danh mục loại phòng", "xem loại phòng" -> ToolExecutor.QuickLookup.ROOM_TYPES;
            case "giờ nhận và trả phòng là mấy giờ", "giờ nhận và trả phòng", "giờ nhận phòng", "giờ trả phòng"
                    -> ToolExecutor.QuickLookup.HOTEL_POLICY;
            default -> null;
        };
        if (lookup != null) {
            var result = session.quickLookup(lookup);
            return Optional.of(new AiStructuredResponse(result.intent(), List.of(), null));
        }

        var adults = ADULTS.matcher(text);
        if (adults.matches()) {
            return search(null, null, Integer.parseInt(adults.group(1)), null);
        }
        var stay = STAY.matcher(text);
        if (state.adults() != null && stay.matches()) {
            try {
                return search(LocalDate.parse(stay.group(1), DATE), LocalDate.parse(stay.group(2), DATE),
                        null, Integer.parseInt(stay.group(3)));
            } catch (DateTimeParseException e) {
                throw new BusinessException(AssistantErrorCode.INVALID_SEARCH);
            }
        }
        return Optional.empty();
    }

    private static Optional<AiStructuredResponse> search(LocalDate checkIn, LocalDate checkOut, Integer adults, Integer children) {
        var update = new RoomSearchUpdate(checkIn, checkOut, adults, children, null, null, null, null,
                List.of(), false, false, false, false, false);
        return Optional.of(new AiStructuredResponse(ChatIntent.SEARCH_ROOM, List.of(), update));
    }
}
