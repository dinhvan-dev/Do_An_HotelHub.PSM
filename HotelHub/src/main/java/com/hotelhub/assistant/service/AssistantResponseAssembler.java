package com.hotelhub.assistant.service;

import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.domain.ChatMissingField;
import com.hotelhub.assistant.dto.response.AiStructuredResponse;
import com.hotelhub.assistant.dto.response.ChatResponse;
import com.hotelhub.assistant.dto.response.RoomRecommendationResponse;
import com.hotelhub.assistant.tool.BookingTool;
import com.hotelhub.assistant.tool.RoomDetailTool;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
public class AssistantResponseAssembler {
    private final BookingTool booking;

    public AssistantResponseAssembler(BookingTool booking) {
        this.booking = booking;
    }

    public ChatResponse offline(String conversationId, RoomSearchMemory state) {
        var prompts = state.missingFields().isEmpty()
                ? List.of("Tìm phòng trống", "Xem hạng phòng")
                : List.of("Tìm phòng cho 2 người lớn", "Xem hạng phòng", "Giờ nhận và trả phòng");
        String next = state.missingFields().isEmpty()
                ? "Chọn “Tìm phòng trống” để kiểm tra lại theo tiêu chí trước đó."
                : "Bạn có thể tìm trực tiếp, ví dụ “Ngày mai ở 2 đêm, chỉ 2 người lớn”.";
        return new ChatResponse(conversationId, "AI tạm thời chưa phản hồi. Tôi chưa áp dụng yêu cầu vừa rồi. " + next,
                ChatIntent.UNKNOWN, List.of(), List.of(), prompts, state.missingFields());
    }

    public ChatResponse assemble(String conversationId, Optional<AiStructuredResponse> model, ToolExecutor.Session session) {
        var intent = model.map(AiStructuredResponse::getIntent).orElse(ChatIntent.UNKNOWN);
        var missing = model.map(AiStructuredResponse::getMissingFields).orElse(List.of());
        var search = session.lastSearch();
        boolean incompleteSearch = intent == ChatIntent.SEARCH_ROOM && !missing.isEmpty()
                && model.map(AiStructuredResponse::getSearchUpdate).isPresent();
        if (search != null && !incompleteSearch) {
            return searchResponse(conversationId, search);
        }
        var lookup = session.lastLookup();
        if (lookup != null && missing.isEmpty()) {
            return new ChatResponse(conversationId, lookupMessage(lookup), lookup.intent(),
                    List.of(), List.of(), List.of(), List.of());
        }

        var message = missing.isEmpty() ? messageFor(intent) : clarification(missing);
        var suggestions = switch (intent) {
            case GENERAL_CHAT, UNKNOWN -> List.of("Resort có những loại phòng nào?", "Tôi muốn tìm phòng trống.");
            case ROOM_DETAIL, COMPARE_ROOMS -> List.of("Cho tôi xem danh mục loại phòng.");
            default -> List.<String>of();
        };
        if (missing.contains(ChatMissingField.CHILDREN)) {
            suggestions = List.of("Không có trẻ em", "1 trẻ em", "2 trẻ em");
        }
        return new ChatResponse(conversationId, message, intent, List.of(), List.of(), suggestions, missing);
    }

    private ChatResponse searchResponse(String conversationId, ToolExecutor.Result<List<RoomRecommendationResponse>> search) {
        var rooms = search.status() == ToolExecutor.Status.SUCCESS ? search.data() : List.<RoomRecommendationResponse>of();
        String message = switch (search.status()) {
            case INVALID_INPUT, NOT_FOUND -> search.error() + ". Bạn vui lòng kiểm tra lại tiêu chí tìm phòng.";
            case UNAVAILABLE -> "Tôi chưa thể kiểm tra phòng theo yêu cầu này. Bạn vui lòng thử lại sau.";
            case EMPTY -> "Chưa tìm thấy loại phòng phù hợp với các tiêu chí vừa tra cứu. Bạn muốn đổi ngày ở hoặc ngân sách không?";
            case SUCCESS -> "Tôi tìm thấy %d lựa chọn phù hợp. Xem giá cơ bản mỗi đêm và số phòng còn trống trên các thẻ phòng. "
                    .formatted(rooms.size()) + "HotelHub sẽ kiểm tra lại giá và tình trạng phòng ở bước đặt phòng.";
        };
        return new ChatResponse(conversationId, message, ChatIntent.SEARCH_ROOM, rooms, booking.actions(rooms),
                List.of(), List.of());
    }

    private String lookupMessage(ToolExecutor.Lookup lookup) {
        var result = lookup.result();
        return switch (result.status()) {
            case INVALID_INPUT, NOT_FOUND -> result.error() + ". Bạn vui lòng kiểm tra lại thông tin cần tra cứu.";
            case UNAVAILABLE -> "Tôi chưa thể tra cứu thông tin HotelHub. Bạn vui lòng thử lại sau.";
            case EMPTY -> "Chưa tìm thấy hạng phòng hoặc loại phòng phù hợp trong danh mục đang kinh doanh.";
            case SUCCESS -> switch (result.data()) {
                case RoomTypeResponse room -> detailMessage(room);
                case RoomDetailTool.CatalogPage<?> page -> catalogMessage(page);
                case String policy -> policy;
                default -> "Bạn muốn tra cứu thông tin nào tại HotelHub?";
            };
        };
    }

    private String detailMessage(RoomTypeResponse room) {
        var message = new StringBuilder(room.name());
        if (room.description() != null && !room.description().isBlank()) {
            message.append('\n').append(room.description());
        }
        if (room.amenities() != null && !room.amenities().isEmpty()) {
            message.append("\nTiện nghi gồm ").append(String.join(", ", room.amenities().stream().sorted().toList())).append('.');
        }
        if (room.basePrice() != null) {
            message.append("\nGiá cơ bản ").append(room.basePrice().stripTrailingZeros().toPlainString()).append(" VND mỗi đêm.");
        }
        return message.append("\nBạn có thể gửi ngày ở và số khách để tôi kiểm tra phòng trống.").toString();
    }

    private String catalogMessage(RoomDetailTool.CatalogPage<?> page) {
        String names = page.items().stream().map(item -> switch (item) {
            case RoomTypeResponse type -> type.name();
            case RoomCategoryResponse category -> category.name();
            default -> "";
        }).distinct().filter(name -> !name.isBlank()).collect(Collectors.joining("\n• "));
        return "Danh mục đang kinh doanh của HotelHub\n• " + names
                + (page.hasNext() ? "\nBạn muốn xem trang tiếp theo không?" : "");
    }

    private String clarification(List<ChatMissingField> missingFields) {
        if (missingFields.equals(List.of(ChatMissingField.CHECK_IN_DATE, ChatMissingField.CHECK_OUT_DATE,
                ChatMissingField.CHILDREN))) {
            var example = AssistantShortcuts.stayExample(ChatMemoryService.today().plusDays(7));
            return "Bạn cho tôi biết ngày nhận phòng, ngày trả phòng và số trẻ em (0 nếu không có) nhé. "
                    + "Ví dụ “" + example + "”.";
        }
        String labels = missingFields.stream().map(field -> switch (field) {
            case CHECK_IN_DATE -> "ngày nhận phòng";
            case CHECK_OUT_DATE -> "ngày trả phòng";
            case ADULTS -> "số người lớn";
            case CHILDREN -> "số trẻ em (0 nếu không có)";
        }).collect(Collectors.joining(", "));
        return "Bạn vui lòng cho tôi biết " + labels + " để kiểm tra phòng trống nhé.";
    }

    private String messageFor(ChatIntent intent) {
        return switch (intent) {
            case GENERAL_CHAT -> "Xin chào! Tôi có thể giúp bạn tìm phòng, xem loại phòng và tra cứu chính sách HotelHub.";
            case SEARCH_ROOM -> "Tôi chưa có kết quả tra cứu. Bạn vui lòng gửi ngày nhận phòng, ngày trả phòng, số người lớn và số trẻ em.";
            case ROOM_DETAIL -> "Bạn muốn xem thông tin của loại phòng nào?";
            case COMPARE_ROOMS -> "Bạn muốn so sánh những loại phòng nào? Tôi có thể tra cứu thông tin từ danh mục HotelHub.";
            case HOTEL_POLICY -> "Tôi chưa truy xuất được chính sách. Bạn vui lòng nêu chính sách cần hỏi hoặc liên hệ bộ phận đặt phòng.";
            case RESORT_SERVICE -> "Bạn muốn tìm hiểu dịch vụ nào? Bộ phận đặt phòng có thể xác nhận thông tin dịch vụ và lịch phục vụ.";
            case BOOKING_DRAFT -> "Bạn có thể bấm tiếp tục đặt phòng trên thẻ phòng đã tra cứu. Nếu cần tra lại, hãy gửi ngày ở và số khách.";
            case BOOKING_LOOKUP -> "Bạn có thể xem đơn trong mục đặt phòng của tài khoản hoặc liên hệ bộ phận đặt phòng để được hỗ trợ.";
            case UNKNOWN -> "Bạn muốn tìm phòng trống, xem loại phòng hay hỏi về chính sách HotelHub?";
        };
    }
}
