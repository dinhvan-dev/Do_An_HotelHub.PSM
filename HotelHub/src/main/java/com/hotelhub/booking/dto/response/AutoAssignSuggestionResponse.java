package com.hotelhub.booking.dto.response;

import com.hotelhub.booking.domain.FloorPreference;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.response.RoomResponse;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutoAssignSuggestionResponse {

    private String bookingId;
    private String bookingCode;
    private FloorPreference floorPreference;
    private RoomViewType viewPreference;
    private boolean preferAdjacentRooms;
    private boolean preferQuietRoom;
    private String specialRequests;
    private boolean allItemsAssignable;
    private List<ItemRoomSuggestion> itemSuggestions;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ItemRoomSuggestion {
        private String bookingItemId;
        private String roomTypeId;
        private String roomTypeName;
        private String roomCategoryName;
        private String bedConfiguration;
        private Integer adults;
        private Integer children;
        private String currentAssignedRoomId;
        private String currentAssignedRoomNumber;
        private RoomResponse suggestedRoom;
        private List<String> matchReasons;
        private List<RoomResponse> candidateRooms;
    }
}
