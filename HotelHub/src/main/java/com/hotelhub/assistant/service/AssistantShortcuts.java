package com.hotelhub.assistant.service;

import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.dto.response.AiStructuredResponse;
import com.hotelhub.assistant.dto.response.RoomSearchUpdate;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.tool.RoomDetailTool;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.common.exception.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Handle unambiguous prompts and search fields. Leave free-form and compound requests to Gemini. */
final class AssistantShortcuts {
    private static final Set<String> GREETINGS = Set.of("xin chào", "xin chao", "chào", "chào bạn", "hello", "hi");
    private static final Pattern POLICY_TIME = Pattern.compile(
            "(?:theo chính sách (?:resort|khách sạn),? )?(?:(?:tôi|mình|khách) (?:cần |phải |được )?)?"
            + "(?:giờ )?(?:(?:nhận|trả) phòng|check[ -]?(?:in|out)) "
            + "(?:(?:trước|từ|lúc|là|vào) )?mấy giờ(?: ạ)?");
    private static final Pattern CATEGORY = Pattern.compile("(?U)\\b(?:hạng (?:phòng )?|phòng )(tiêu chuẩn|cao cấp|thượng hạng|tổng thống)\\b");
    private static final String DATE_TEXT = "\\d{1,2}/\\d{1,2}/\\d{4}";
    private static final String GUESTS = "(?<adults>[1-9]|10) người lớn(?:, (?<children>không có|[0-6]) trẻ em)?";
    private static final String BUDGET = "(?:, tối đa (?<budget>\\d{1,12}|\\d{1,3}(?:\\.\\d{3}){1,3}) (?:đồng|vnd)/đêm)?";
    private static final Pattern SEARCH_BY_GUESTS = Pattern.compile("(?:(?:tôi|mình) muốn )?tìm phòng(?: trống)? cho "
            + GUESTS + "(?:, trả(?: phòng)?(?: ngày)? (?<checkOut>" + DATE_TEXT + "))?" + BUDGET);
    private static final Pattern SEARCH_BY_DATES = Pattern.compile(
            "(?:tìm phòng(?: trống)? từ|nhận(?: phòng)?)(?: ngày)? (?<checkIn>" + DATE_TEXT + ")"
            + ",? (?:đến|trả(?: phòng)?)(?: ngày)? (?<checkOut>" + DATE_TEXT + ")"
            + "(?:,? (?:cho )?" + GUESTS + ")?" + BUDGET);
    private static final Pattern STAY = Pattern.compile(
            "(" + DATE_TEXT + ")\\s*[-–]\\s*(" + DATE_TEXT + "),? (không có|[0-6]) trẻ em");
    private static final Pattern CHECK_IN_REPLY = Pattern.compile(
            "(?:ngày )?nhận(?: phòng)?(?: là| vào)?(?: ngày)? (" + DATE_TEXT + ")");
    private static final Pattern CHECK_OUT_REPLY = Pattern.compile(
            "(?:ngày )?trả(?: phòng)?(?: là| vào)?(?: ngày)? (" + DATE_TEXT + ")");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d/M/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private AssistantShortcuts() {}

    static String stayExample(LocalDate checkIn) {
        return DATE.format(checkIn) + " - " + DATE.format(checkIn.plusDays(1)) + ", 0 trẻ em";
    }

    static Optional<AiStructuredResponse> resolve(String message, RoomSearchMemory state, ToolExecutor.Session session) {
        String text = message.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceFirst("[?!.]+$", "").strip();
        if (GREETINGS.contains(text)) {
            return Optional.of(new AiStructuredResponse(ChatIntent.GENERAL_CHAT, List.of(), null));
        }
        var lookup = switch (text) {
            case "resort có những hạng phòng nào", "hotelhub có những hạng phòng nào", "có những hạng phòng nào",
                    "xem hạng phòng" -> ToolExecutor.QuickLookup.ROOM_CATEGORIES;
            case "resort có những loại phòng nào", "hotelhub có những loại phòng nào", "có những loại phòng nào",
                    "cho tôi xem danh mục loại phòng", "xem loại phòng" -> ToolExecutor.QuickLookup.ROOM_TYPES;
            case "giờ nhận và trả phòng là mấy giờ", "giờ nhận và trả phòng", "giờ nhận phòng", "giờ trả phòng"
                    -> ToolExecutor.QuickLookup.HOTEL_POLICY;
            default -> POLICY_TIME.matcher(text).matches() ? ToolExecutor.QuickLookup.HOTEL_POLICY : null;
        };
        if (lookup != null) {
            var result = session.quickLookup(lookup);
            return Optional.of(new AiStructuredResponse(result.intent(), List.of(), null));
        }

        if (text.equals("tìm lại từ đầu")) {
            var reset = new RoomSearchUpdate(null, null, null, null, null, null, null, null,
                    List.of(), true, false, false, false, true, null, false);
            return Optional.of(new AiStructuredResponse(ChatIntent.SEARCH_ROOM, List.of(), reset));
        }
        if (text.equals("tôi muốn tìm phòng trống") || text.equals("tìm phòng trống")) {
            return search(state, null, null, null, null, null);
        }
        var guestsFirst = SEARCH_BY_GUESTS.matcher(text);
        if (guestsFirst.matches()) {
            return search(state, null, guestsFirst.group("checkOut"), guestsFirst.group("adults"),
                    guestsFirst.group("children"), guestsFirst.group("budget"));
        }
        var datesFirst = SEARCH_BY_DATES.matcher(text);
        if (datesFirst.matches()) {
            return search(state, datesFirst.group("checkIn"), datesFirst.group("checkOut"), datesFirst.group("adults"),
                    datesFirst.group("children"), datesFirst.group("budget"));
        }
        if (state.adults() != null) {
            var stay = STAY.matcher(text);
            if (stay.matches()) {
                return search(state, stay.group(1), stay.group(2), null, stay.group(3), null);
            }
        }
        var checkIn = CHECK_IN_REPLY.matcher(text);
        if (checkIn.matches()) return search(state, checkIn.group(1), null, null, null, null);
        var checkOut = CHECK_OUT_REPLY.matcher(text);
        if (checkOut.matches()) return search(state, null, checkOut.group(1), null, null, null);
        if (text.matches(DATE_TEXT)) {
            if (state.checkInDate() == null && state.checkOutDate() != null) return search(state, text, null, null, null, null);
            if (state.checkInDate() != null && state.checkOutDate() == null) return search(state, null, text, null, null, null);
        }
        if (state.adults() != null && state.children() == null && text.matches("[0-6]")) {
            return search(state, null, null, null, text, null);
        }
        var category = CATEGORY.matcher(text);
        if (category.find()) {
            // Match the guest-facing label, but trust only a unique active ID from the current catalog.
            var name = category.group(1);
            var rest = category.replaceFirst(" ").strip();
            return VietnameseRoomSearch.parse(rest, state, () -> categoryId(session, name));
        }
        if (text.matches("(?:có )?(?:phòng nào )?rẻ hơn(?: không)?")) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                    "Bạn muốn giới hạn giá mỗi đêm ở mức nào? Ví dụ “Dưới 1 triệu”. Tôi sẽ giữ các tiêu chí còn lại.");
        }
        return VietnameseRoomSearch.parse(text, state);
    }

    private static String categoryId(ToolExecutor.Session session, String name) {
        var lookupResult = session.quickLookup(ToolExecutor.QuickLookup.ROOM_CATEGORIES).result();
        if (lookupResult.data() instanceof RoomDetailTool.CatalogPage<?> page) {
            var ids = page.items().stream().filter(RoomCategoryResponse.class::isInstance)
                    .map(RoomCategoryResponse.class::cast)
                    .filter(item -> item.active() && name.equalsIgnoreCase(item.name()))
                    .map(RoomCategoryResponse::categoryId).distinct().toList();
            if (ids.size() == 1) return ids.getFirst();
        }
        throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                "Tôi chưa xác minh được hạng phòng này. Bạn chọn “Xem hạng phòng” để kiểm tra danh mục hiện tại nhé.");
    }

    private static Optional<AiStructuredResponse> search(RoomSearchMemory state, String checkInText, String checkOutText,
                                                         String adultsText, String childrenText, String budgetText) {
        LocalDate checkIn = parseDate(checkInText);
        LocalDate checkOut = parseDate(checkOutText);
        if (checkIn != null || checkOut != null) {
            validateDates(checkIn != null ? checkIn : state.checkInDate(),
                    checkOut != null ? checkOut : state.checkOutDate());
        }
        Integer adults = adultsText == null ? null : Integer.valueOf(adultsText);
        if ("không có".equals(childrenText)) {
            childrenText = "0";
        }
        Integer children = childrenText == null ? null : Integer.valueOf(childrenText);
        BigDecimal budget = budgetText == null ? null : new BigDecimal(budgetText.replace(".", ""));
        var update = new RoomSearchUpdate(checkIn, checkOut, adults, children, budget, null, null, null,
                List.of(), false, false, false, false, true, null, false);
        return Optional.of(new AiStructuredResponse(ChatIntent.SEARCH_ROOM, List.of(), update));
    }

    static LocalDate parseDate(String dateText) {
        try {
            return dateText == null ? null : LocalDate.parse(dateText, DATE);
        } catch (DateTimeParseException e) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                    "Một ngày bạn nhập không tồn tại. Bạn vui lòng kiểm tra lại ngày theo dạng ngày/tháng/năm nhé.");
        }
    }

    static void validateDates(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn != null && checkOut != null) {
            if (!checkOut.isAfter(checkIn)) {
                throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                        "Ngày trả phòng phải sau ngày nhận phòng. Bạn vui lòng gửi lại ngày nhận và ngày trả phòng nhé.");
            }
            if (ChronoUnit.DAYS.between(checkIn, checkOut) > RoomSearchMemory.MAX_STAY_NIGHTS) {
                throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                        "Bạn vui lòng chọn kỳ lưu trú tối đa " + RoomSearchMemory.MAX_STAY_NIGHTS + " đêm nhé.");
            }
        }
        var today = ChatMemoryService.today();
        if (checkIn != null && checkIn.isBefore(today)) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                    "Ngày nhận phòng đã qua. Bạn vui lòng chọn ngày nhận phòng từ hôm nay trở đi nhé.");
        }
        if (checkOut != null && !checkOut.isAfter(today)) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                    "Ngày trả phòng phải sau hôm nay. Bạn vui lòng chọn lại ngày trả phòng nhé.");
        }
    }
}
