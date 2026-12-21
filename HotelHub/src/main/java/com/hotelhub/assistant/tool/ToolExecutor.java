package com.hotelhub.assistant.tool;

import com.hotelhub.assistant.domain.BedPreference;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.assistant.dto.response.RoomRecommendationResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.ai.util.json.JsonParser;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

@Component
@Slf4j
public class ToolExecutor {
    private static final int MAX_TOOL_ARGUMENT_CHARS = 4096;
    private static final ObjectReader ARGUMENT_READER = new ObjectMapper(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).build()).build())
            .readerFor(JsonNode.class)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final RoomSearchTool search;
    private final RoomDetailTool details;
    private final HotelPolicyTool policies;
    private final AiProperties properties;

    public ToolExecutor(RoomSearchTool search, RoomDetailTool details, HotelPolicyTool policies, AiProperties properties) {
        this.search = search;
        this.details = details;
        this.policies = policies;
        this.properties = properties;
    }

    public Session newSession() {
        return new Session(search, details, policies, properties);
    }

    public enum Status { SUCCESS, EMPTY, INVALID_INPUT, NOT_FOUND, UNAVAILABLE }

    public enum QuickLookup { ROOM_CATEGORIES, ROOM_TYPES, HOTEL_POLICY }

    public record Lookup(ChatIntent intent, Result<?> result) {}

    public record Result<T>(Status status, T data, Integer code, String error) {
        static <T> Result<T> success(T data) {
            return new Result<>(Status.SUCCESS, data, null, null);
        }

        static <T> Result<T> empty(T data) {
            return new Result<>(Status.EMPTY, data, null, null);
        }

        static <T> Result<T> failure(AssistantErrorCode code) {
            Status status = switch (code) {
                case INVALID_SEARCH, INVALID_TOOL_INPUT -> Status.INVALID_INPUT;
                case ROOM_CATEGORY_NOT_FOUND, ROOM_TYPE_NOT_FOUND -> Status.NOT_FOUND;
                default -> Status.UNAVAILABLE;
            };
            return new Result<>(status, null, code.getCode(), code.getMessage());
        }
    }

    public static final class Session {
        static final String SEARCH_TOOL = "searchAvailableRooms";
        private static final String POLICY_TOOL = "getHotelPolicy";
        private final RoomSearchTool search;
        private final RoomDetailTool details;
        private final HotelPolicyTool policies;
        private final int maxToolCalls;
        private final long deadline;
        private volatile int calls;
        private volatile Result<List<RoomRecommendationResponse>> lastSearch;
        private volatile RoomSearchRequest lastAppliedSearch;
        private volatile Lookup lastLookup;

        Session(RoomSearchTool search, RoomDetailTool details, HotelPolicyTool policies, AiProperties properties) {
            this.search = search;
            this.details = details;
            this.policies = policies;
            this.maxToolCalls = properties.maxToolCalls();
            this.deadline = System.nanoTime() + properties.requestTimeout().toNanos();
        }

        public Result<List<RoomRecommendationResponse>> lastSearch() {
            return lastSearch;
        }

        public RoomSearchRequest lastAppliedSearch() {
            return lastAppliedSearch;
        }

        public synchronized void searchWithMemory(RoomSearchRequest criteria) {
            startTool();
            executeSearch(() -> criteria);
            checkDeadline();
        }

        public Lookup lastLookup() {
            return lastLookup;
        }

        public synchronized Lookup quickLookup(QuickLookup request) {
            startTool();
            switch (request) {
                case ROOM_CATEGORIES -> getRoomCategories(0);
                case ROOM_TYPES -> getRoomTypes(null, 0);
                case HOTEL_POLICY -> getHotelPolicy();
            }
            checkDeadline();
            return lastLookup;
        }

        public boolean hasToolCalls() {
            return calls > 0;
        }

        public ToolCallback[] callbacks() {
            return Arrays.stream(ToolCallbacks.from(this)).map(this::guarded).toArray(ToolCallback[]::new);
        }

        private ToolCallback guarded(ToolCallback delegate) {
            JsonNode fields = argumentFields(delegate.getToolDefinition());
            return new ToolCallback() {
                @Override
                public ToolDefinition getToolDefinition() {
                    return delegate.getToolDefinition();
                }

                @Override
                public ToolMetadata getToolMetadata() {
                    return delegate.getToolMetadata();
                }

                @Override
                public String call(String input) {
                    return call(input, null);
                }

                @Override
                public String call(String input, ToolContext context) {
                    return invoke(delegate, fields, input, context);
                }
            };
        }

        private synchronized String invoke(ToolCallback delegate, JsonNode fields, String input, ToolContext context) {
            startTool();
            String toolName = delegate.getToolDefinition().name();
            if (!validArguments(fields, input)) {
                return recordFailure(toolName, AssistantErrorCode.INVALID_TOOL_INPUT);
            }
            try {
                String output = delegate.call(input, context);
                checkDeadline();
                return output;
            } catch (BusinessException e) {
                throw e;
            } catch (RuntimeException e) {
                return recordFailure(toolName, callbackError(toolName, e));
            }
        }

        private String recordFailure(String toolName, AssistantErrorCode code) {
            if (SEARCH_TOOL.equals(toolName)) {
                lastAppliedSearch = null;
                lastSearch = Result.failure(code);
            } else {
                lastLookup = new Lookup(lookupIntent(toolName), Result.failure(code));
            }
            return JsonParser.toJson(Result.failure(code));
        }

        private void startTool() {
            checkDeadline();
            if (calls >= maxToolCalls) {
                // Throw before parsing or running another tool.
                throw new BusinessException(AssistantErrorCode.TOOL_LIMIT);
            }
            calls++;
        }

        private void checkDeadline() {
            if (Thread.currentThread().isInterrupted() || System.nanoTime() - deadline >= 0) {
                throw new BusinessException(AssistantErrorCode.AI_TIMEOUT);
            }
        }

        @Tool(name = SEARCH_TOOL, description = "Tra phòng trống cho một phòng theo ngày và số khách. Giá cơ bản mỗi đêm tính bằng VND.")
        public Result<List<RoomRecommendationResponse>> searchAvailableRooms(
                @ToolParam(description = "Ngày nhận phòng yyyy-MM-dd") String checkInDate,
                @ToolParam(description = "Ngày trả phòng yyyy-MM-dd") String checkOutDate,
                @ToolParam(description = "Số người lớn trong một phòng") Integer adults,
                @ToolParam(description = "Số trẻ em trong một phòng, 0 nếu khách xác nhận không có") Integer children,
                @ToolParam(required = false, description = "Ngân sách tối đa mỗi phòng mỗi đêm bằng VND") BigDecimal maxPricePerNight,
                @ToolParam(required = false, description = "ID hạng phòng đang kinh doanh từ danh mục") String roomCategoryId,
                @ToolParam(required = false, description = "Hướng nhìn của loại phòng: OCEAN, CITY, GARDEN, POOL, MOUNTAIN, COURTYARD") String viewType,
                @ToolParam(required = false, description = "Loại giường SINGLE (đơn) hoặc DOUBLE (đôi)") String bed) {
            return executeSearch(() -> new RoomSearchRequest(parseDate(checkInDate), parseDate(checkOutDate), adults,
                    children, maxPricePerNight, roomCategoryId, parseView(viewType), parseBed(bed)));
        }

        private Result<List<RoomRecommendationResponse>> executeSearch(Supplier<RoomSearchRequest> input) {
            lastAppliedSearch = null;
            lastSearch = execute(SEARCH_TOOL, () -> {
                var criteria = input.get();
                var rooms = search.search(criteria);
                lastAppliedSearch = criteria;
                return rooms.isEmpty() ? Result.empty(rooms) : Result.success(rooms);
            });
            return lastSearch;
        }

        @Tool(description = "Lấy danh mục loại phòng đang kinh doanh. Dùng hasNext để biết còn trang tiếp theo.")
        public Result<RoomDetailTool.CatalogPage<?>> getRoomTypes(
                @ToolParam(required = false, description = "ID hạng phòng từ danh mục") String roomCategoryId,
                @ToolParam(required = false, description = "Số trang bắt đầu từ 0") Integer page) {
            return lookup("getRoomTypes", () -> catalogResult(details.listTypes(roomCategoryId, page)));
        }

        @Tool(description = "Lấy các hạng phòng đang kinh doanh và ID của chúng. Dùng hasNext để biết còn trang tiếp theo.")
        public Result<RoomDetailTool.CatalogPage<?>> getRoomCategories(
                @ToolParam(required = false, description = "Số trang bắt đầu từ 0") Integer page) {
            return lookup("getRoomCategories", () -> catalogResult(details.listCategories(page)));
        }

        @Tool(description = "Tra chi tiết loại phòng đang kinh doanh theo ID từ danh mục hoặc kết quả tìm phòng.")
        public Result<RoomTypeResponse> getRoomDetails(@ToolParam(description = "ID loại phòng, dùng roomTypeId") String roomTypeId) {
            return lookup("getRoomDetails", () -> Result.success(details.detail(roomTypeId)));
        }

        @Tool(name = POLICY_TOOL, description = "Tra cứu nội dung chính sách HotelHub đã được cấu hình.")
        public Result<String> getHotelPolicy() {
            return lookup(POLICY_TOOL, () -> Result.success(policies.getPolicy()));
        }

        private <T> Result<T> lookup(String toolName, Supplier<Result<T>> operation) {
            Result<T> result = execute(toolName, operation);
            lastLookup = new Lookup(lookupIntent(toolName), result);
            return result;
        }

        private ChatIntent lookupIntent(String toolName) {
            return POLICY_TOOL.equals(toolName) ? ChatIntent.HOTEL_POLICY : ChatIntent.ROOM_DETAIL;
        }
    }

    private static JsonNode argumentFields(ToolDefinition definition) {
        try {
            JsonNode schema = ARGUMENT_READER.readValue(definition.inputSchema());
            return schema.path("properties");
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid schema for assistant tool " + definition.name());
        }
    }

    private static boolean validArguments(JsonNode fields, String input) {
        if (input == null || input.length() > MAX_TOOL_ARGUMENT_CHARS) return false;
        try {
            JsonNode arguments = ARGUMENT_READER.readValue(input);
            if (!arguments.isObject()) return false;
            return arguments.properties().stream().allMatch(field -> {
                var declared = fields.get(field.getKey());
                return declared != null && validArgument(declared.path("type").asText(), field.getValue());
            });
        } catch (JsonProcessingException | IllegalArgumentException e) {
            // Avoid passing malformed content to Spring AI's logging argument converter.
            return false;
        }
    }

    private static boolean validArgument(String type, JsonNode value) {
        if (value.isNull()) return true;
        return switch (type) {
            case "string" -> value.isTextual() && value.textValue().length() <= 128;
            case "integer" -> value.isIntegralNumber() && value.canConvertToInt();
            case "number" -> value.isNumber() && value.decimalValue().precision() <= 20
                    && Math.abs((long) value.decimalValue().scale()) <= 20;
            default -> false;
        };
    }

    private static Result<RoomDetailTool.CatalogPage<?>> catalogResult(RoomDetailTool.CatalogPage<?> page) {
        return page.items().isEmpty() ? Result.empty(page) : Result.success(page);
    }

    private static <T> Result<T> execute(String toolName, Supplier<Result<T>> operation) {
        try {
            return operation.get();
        } catch (BusinessException e) {
            if (e.getErrorCode() instanceof AssistantErrorCode code) {
                return Result.failure(code);
            }
            return Result.failure(unavailable(toolName, e));
        } catch (RuntimeException e) {
            return Result.failure(unavailable(toolName, e));
        }
    }

    private static AssistantErrorCode callbackError(String toolName, RuntimeException failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 16; depth++, cause = cause.getCause()) {
            if (cause instanceof JsonProcessingException || cause instanceof IllegalArgumentException) {
                return AssistantErrorCode.INVALID_TOOL_INPUT;
            }
        }
        return unavailable(toolName, failure);
    }

    private static AssistantErrorCode unavailable(String toolName, RuntimeException failure) {
        log.warn("Assistant tool failed tool={} errorType={}", toolName, failure.getClass().getSimpleName());
        return AssistantErrorCode.TOOL_DATA_UNAVAILABLE;
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.length() != 10) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH);
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH);
        }
    }

    private static BedPreference parseBed(String value) {
        if (value == null) return null;
        try {
            return BedPreference.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH);
        }
    }

    private static RoomViewType parseView(String value) {
        if (value == null) {
            return null;
        }
        try {
            return RoomViewType.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH);
        }
    }
}
