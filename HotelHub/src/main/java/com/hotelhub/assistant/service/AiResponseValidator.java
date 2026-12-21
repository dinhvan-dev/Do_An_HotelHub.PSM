package com.hotelhub.assistant.service;

import com.hotelhub.assistant.domain.BedPreference;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.ChatMissingField;
import com.hotelhub.assistant.dto.response.AiStructuredResponse;
import com.hotelhub.assistant.dto.response.RoomSearchUpdate;
import com.hotelhub.property.domain.RoomViewType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class AiResponseValidator {
    private static final Pattern FENCED_JSON = Pattern.compile("\\A```(?:json)?\\h*\\R(.*?)\\R```\\z",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Set<String> UPDATE_FIELDS = Set.of("checkInDate", "checkOutDate", "adults", "children",
            "maxPricePerNight", "roomCategoryId", "viewType", "selectedRoomTypeId", "clearFields", "reset", "clearBudget",
            "bed", "clearBed", "clearCategory", "clearView", "clearSelection");
    private final ObjectReader reader;

    public AiResponseValidator(ObjectMapper mapper) {
        reader = mapper.readerFor(JsonNode.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    public Optional<AiStructuredResponse> validate(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 2048) {
            return Optional.empty();
        }
        try {
            String json = raw.strip();
            var fence = FENCED_JSON.matcher(json);
            JsonNode root = reader.readValue(fence.matches() ? fence.group(1) : json);
            if (!root.isObject() || root.size() != (root.has("searchUpdate") ? 3 : 2)
                    || !root.path("intent").isTextual() || !root.path("missingFields").isArray()) {
                return Optional.empty();
            }
            var intent = ChatIntent.valueOf(root.get("intent").textValue());
            var missingFields = readFields(root.get("missingFields"));
            boolean bookingIntent = intent == ChatIntent.SEARCH_ROOM || intent == ChatIntent.BOOKING_DRAFT;
            if (!bookingIntent && (!missingFields.isEmpty() || root.has("searchUpdate"))) {
                return Optional.empty();
            }
            return Optional.of(new AiStructuredResponse(intent, missingFields, readUpdate(root.get("searchUpdate"))));
        } catch (JsonProcessingException | IllegalArgumentException | DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private RoomSearchUpdate readUpdate(JsonNode node) {
        if (node == null) return null;
        if (!node.isObject() || !UPDATE_FIELDS.containsAll(node.properties().stream().map(Map.Entry::getKey).toList())) {
            throw new IllegalArgumentException("Invalid search update");
        }
        String bed = readText(node, "bed", 10);
        String view = readText(node, "viewType", 16);
        return new RoomSearchUpdate(readDate(node, "checkInDate"), readDate(node, "checkOutDate"),
                readCount(node, "adults", 1, 10), readCount(node, "children", 0, 6), readBudget(node),
                readText(node, "roomCategoryId", 128), view == null ? null : RoomViewType.valueOf(view),
                readText(node, "selectedRoomTypeId", 128), readFields(node.get("clearFields")),
                readFlag(node, "reset"), readFlag(node, "clearBudget"),
                readFlag(node, "clearCategory"), readFlag(node, "clearView"), readFlag(node, "clearSelection"),
                bed == null ? null : BedPreference.valueOf(bed), readFlag(node, "clearBed"));
    }

    private List<ChatMissingField> readFields(JsonNode node) {
        if (node == null) return List.of();
        if (!node.isArray()) throw new IllegalArgumentException("Invalid fields");
        var fields = EnumSet.noneOf(ChatMissingField.class);
        for (JsonNode field : node) {
            if (!field.isTextual() || !fields.add(ChatMissingField.valueOf(field.textValue()))) {
                throw new IllegalArgumentException("Invalid fields");
            }
        }
        return List.copyOf(fields);
    }

    private LocalDate readDate(JsonNode node, String key) {
        String value = readText(node, key, 10);
        if (value == null) return null;
        if (value.length() != 10) throw new IllegalArgumentException(key);
        return LocalDate.parse(value);
    }

    private String readText(JsonNode node, String key, int maxLength) {
        if (!node.has(key)) return null;
        JsonNode field = node.get(key);
        if (!field.isTextual() || field.textValue().isBlank() || field.textValue().length() > maxLength) {
            throw new IllegalArgumentException(key);
        }
        return field.textValue().strip();
    }

    private Integer readCount(JsonNode node, String key, int min, int max) {
        if (!node.has(key)) return null;
        JsonNode field = node.get(key);
        if (!field.isIntegralNumber() || !field.canConvertToInt() || field.intValue() < min || field.intValue() > max) {
            throw new IllegalArgumentException(key);
        }
        return field.intValue();
    }

    private BigDecimal readBudget(JsonNode node) {
        if (!node.has("maxPricePerNight")) return null;
        var field = node.get("maxPricePerNight");
        if (!field.isNumber()) throw new IllegalArgumentException("maxPricePerNight");
        var value = field.decimalValue();
        if (value.signum() < 0 || value.precision() > 20 || Math.abs((long) value.scale()) > 20) {
            throw new IllegalArgumentException("maxPricePerNight");
        }
        return value;
    }

    private boolean readFlag(JsonNode node, String key) {
        if (!node.has(key)) return false;
        if (!node.get(key).isBoolean()) throw new IllegalArgumentException(key);
        return node.get(key).booleanValue();
    }
}
