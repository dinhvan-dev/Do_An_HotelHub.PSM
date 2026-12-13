package com.hotelhub.assistant.tool;

import com.hotelhub.assistant.domain.ChatActionType;
import com.hotelhub.assistant.dto.request.BookingDraftRequest;
import com.hotelhub.assistant.dto.response.ChatActionResponse;
import com.hotelhub.assistant.dto.response.RoomRecommendationResponse;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BookingTool {
    // Tạo hành động UI từ dữ liệu backend. Không cung cấp công cụ ghi dữ liệu cho Gemini.
    public List<ChatActionResponse> actions(List<RoomRecommendationResponse> rooms) {
        return rooms.stream()
                .filter(room -> room.getAvailableRoomsCount() != null && room.getAvailableRoomsCount() > 0)
                .map(room -> new ChatActionResponse(
                        ChatActionType.PREPARE_BOOKING_DRAFT, "Chọn " + room.getName(),
                        new BookingDraftRequest(room.getRoomTypeId(), room.getCheckInDate(), room.getCheckOutDate(),
                                room.getAdults(), room.getChildren())))
                .toList();
    }
}
