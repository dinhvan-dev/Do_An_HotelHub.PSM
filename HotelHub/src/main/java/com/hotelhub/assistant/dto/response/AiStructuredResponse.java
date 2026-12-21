package com.hotelhub.assistant.dto.response;

import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.ChatMissingField;
import lombok.Value;

import java.util.List;

@Value
public class AiStructuredResponse {
    public static final String SCHEMA = """
            {
              "type": "object",
              "properties": {
                "intent": {
                  "type": "string",
                  "enum": ["GENERAL_CHAT", "SEARCH_ROOM", "ROOM_DETAIL", "COMPARE_ROOMS", "HOTEL_POLICY",
                           "RESORT_SERVICE", "BOOKING_DRAFT", "BOOKING_LOOKUP", "UNKNOWN"]
                },
                "missingFields": {
                  "type": "array",
                  "items": {"type": "string", "enum": ["CHECK_IN_DATE", "CHECK_OUT_DATE", "ADULTS", "CHILDREN"]},
                  "maxItems": 4
                },
                "searchUpdate": {
                  "type": "object",
                  "properties": {
                    "checkInDate": {"type": "string"},
                    "checkOutDate": {"type": "string"},
                    "adults": {"type": "integer", "minimum": 1, "maximum": 10},
                    "children": {"type": "integer", "minimum": 0, "maximum": 6},
                    "maxPricePerNight": {"type": "number", "minimum": 0},
                    "roomCategoryId": {"type": "string"},
                    "viewType": {"type": "string", "enum": ["OCEAN","CITY","GARDEN","POOL","MOUNTAIN","COURTYARD"]},
                    "bed": {"type": "string", "enum": ["SINGLE", "DOUBLE"]},
                    "clearBed": {"type": "boolean"},
                    "selectedRoomTypeId": {"type": "string"},
                    "clearFields": {"type":"array","items":{"type":"string","enum":["CHECK_IN_DATE","CHECK_OUT_DATE","ADULTS","CHILDREN"]},"maxItems":4},
                    "reset": {"type": "boolean"},
                    "clearBudget": {"type": "boolean"},
                    "clearCategory": {"type": "boolean"},
                    "clearView": {"type": "boolean"},
                    "clearSelection": {"type": "boolean"}
                  }
                }
              },
              "required": ["intent", "missingFields"]
            }
            """;

    ChatIntent intent;
    List<ChatMissingField> missingFields;
    RoomSearchUpdate searchUpdate;
}
