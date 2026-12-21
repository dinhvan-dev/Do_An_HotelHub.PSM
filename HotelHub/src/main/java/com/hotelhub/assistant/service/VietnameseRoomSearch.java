package com.hotelhub.assistant.service;

import com.hotelhub.assistant.domain.BedPreference;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.dto.response.AiStructuredResponse;
import com.hotelhub.assistant.dto.response.RoomSearchUpdate;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.RoomViewType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Consume only understood criteria. Unknown qualifiers must not silently disappear from a search. */
final class VietnameseRoomSearch {
    private static final String DAY = "\\d{1,2}/\\d{1,2}/\\d{4}";
    private static final Pattern RANGE = Pattern.compile("(?<!\\d)(" + DAY + ")\\s*(?:đến|tới|[-–])\\s*(?:ngày )?(" + DAY + ")(?!\\d)");
    private static final Pattern SHORT_RANGE = Pattern.compile("(?U)\\b(\\d{1,2}) (?:đến|tới) (\\d{1,2}) tháng (\\d{1,2}) năm (\\d{4})\\b");
    private static final Pattern RELATIVE = Pattern.compile("(?U)\\b(hôm nay|ngày mai|mai)\\b");
    private static final Pattern STAY_LENGTH = Pattern.compile("(?U)\\b(\\d{1,2}) ngày (\\d{1,2}) đêm\\b");
    private static final Pattern NIGHTS = Pattern.compile("(?U)\\b(\\d{1,2}) đêm\\b");
    private static final Pattern ADULTS = Pattern.compile("(?U)\\b(chỉ có |chỉ )?(10|[1-9]) (?:người lớn|người|khách)\\b");
    private static final Pattern CHILDREN = Pattern.compile("(?U)\\b(không có|không|[0-6]) (?:trẻ em|trẻ|bé)\\b");
    private static final Pattern PRICE = Pattern.compile(
            "(?U)\\b(dưới|tối đa|không quá|ngân sách|tầm|khoảng) (\\d{1,3}(?:[.,]\\d{1,3}){0,3}|\\d{4,12})"
            + "\\s*(?:(triệu|tr|củ)(\\d{1,3})?|đồng|vnd|đ)\\b(?:\\s*(?:mỗi |/|một )đêm)?");
    private static final Pattern FILLER = Pattern.compile(
            "(?U)\\b(?:cho|mình|tôi|muốn|cần|tìm|có|còn|phòng|trống|nào|từ|ngày|giá|ở|và|nhé|ạ|với)\\b|[, ]+");

    private VietnameseRoomSearch() {}

    static Optional<AiStructuredResponse> parse(String text, RoomSearchMemory previous) {
        return parse(text, previous, null);
    }

    static Optional<AiStructuredResponse> parse(String text, RoomSearchMemory previous, Supplier<String> categoryId) {
        // Parse negative phrases only as part of a supported field, never as filler.
        text = text.replaceFirst(" không$", "");
        boolean clearBudget = text.equals("bỏ giới hạn giá");
        boolean clearView = text.equals("mọi hướng phòng");
        boolean clearBed = text.equals("mọi loại giường");
        boolean clearCategory = text.equals("mọi hạng phòng");
        if (clearBudget || clearView || clearBed || clearCategory) text = "";

        LocalDate start = null, end = null;
        var shortRange = SHORT_RANGE.matcher(text);
        if (shortRange.find()) {
            text = shortRange.replaceFirst("$1/$3/$4 đến $2/$3/$4");
        }
        var range = RANGE.matcher(text);
        if (range.find()) {
            start = AssistantShortcuts.parseDate(range.group(1));
            end = AssistantShortcuts.parseDate(range.group(2));
            text = range.replaceFirst(" ");
        } else {
            var relative = RELATIVE.matcher(text);
            if (relative.find()) {
                start = ChatMemoryService.today().plusDays(relative.group().equals("hôm nay") ? 0 : 1);
                text = relative.replaceFirst(" ");
            }
        }

        BigDecimal price = null;
        var budget = PRICE.matcher(text);
        if (budget.find()) {
            String value = budget.group(2);
            if (budget.group(3) != null) {
                if (!value.matches("\\d{1,3}(?:[.,]\\d{1,3})?")) return Optional.empty();
                if (budget.group(4) != null) {
                    if (!value.matches("\\d+")) return Optional.empty();
                    value += "." + budget.group(4);
                }
                price = new BigDecimal(value.replace(',', '.')).movePointRight(6);
            } else {
                if (!value.matches("\\d+|\\d{1,3}(?:\\.\\d{3})+")) return Optional.empty();
                price = new BigDecimal(value.replace(".", ""));
            }
            if (price.signum() <= 0) return Optional.empty();
            if (budget.group(1).equals("dưới")) price = price.subtract(BigDecimal.ONE);
            text = budget.replaceFirst(" ");
        }
        var duration = STAY_LENGTH.matcher(text);
        if (duration.find()) {
            if (Integer.parseInt(duration.group(1)) != Integer.parseInt(duration.group(2)) + 1) {
                throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                        "Số ngày và số đêm chưa khớp. Bạn cho biết ngày nhận và ngày trả phòng nhé.");
            }
            text = duration.replaceFirst("$2 đêm");
        }
        var nights = NIGHTS.matcher(text);
        if (nights.find() && end == null) {
            if (start == null) start = previous.checkInDate();
            if (start == null) throw new BusinessException(AssistantErrorCode.INVALID_SEARCH,
                    "Bạn muốn nhận phòng ngày nào? Hãy gửi ngày nhận và số đêm, ví dụ “Ngày mai ở 2 đêm”.");
            end = start.plusDays(Integer.parseInt(nights.group(1)));
            text = nights.replaceFirst(" ");
        }
        Integer adults = null, children = null;
        var party = ADULTS.matcher(text);
        if (party.find()) {
            adults = Integer.valueOf(party.group(2));
            if (party.group(1) != null) children = 0;
            text = party.replaceFirst(" ");
        }
        var kids = CHILDREN.matcher(text);
        if (kids.find()) {
            if (children != null) return Optional.empty();
            children = kids.group(1).startsWith("không") ? 0 : Integer.valueOf(kids.group(1));
            text = kids.replaceFirst(" ");
        }
        BedPreference bed = null;
        if (text.contains("giường đôi")) {
            bed = BedPreference.DOUBLE;
            text = text.replace("giường đôi", " ");
        } else if (text.contains("giường đơn")) {
            bed = BedPreference.SINGLE;
            text = text.replace("giường đơn", " ");
        }
        RoomViewType view = null;
        text = text.replace("nhìn ra biển", "hướng biển");
        for (var option : RoomViewType.values()) {
            String label = option.getDisplayName().toLowerCase(Locale.ROOT);
            if (text.contains(label)) {
                if (view != null) return Optional.empty();
                view = option;
                text = text.replace(label, " ");
            }
        }
        if (!FILLER.matcher(text).replaceAll("").isBlank()) return Optional.empty();
        if (start == null && adults == null && children == null && price == null && view == null
                && categoryId == null && bed == null && !clearBed && !clearCategory && !clearBudget && !clearView) return Optional.empty();
        if (start != null) AssistantShortcuts.validateDates(start, end != null ? end : previous.checkOutDate());
        var update = new RoomSearchUpdate(start, end, adults, children, price,
                categoryId == null ? null : categoryId.get(), view, null,
                List.of(), false, clearBudget, clearCategory, clearView, true, bed, clearBed);
        return Optional.of(new AiStructuredResponse(ChatIntent.SEARCH_ROOM, List.of(), update));
    }
}
