package com.hotelhub.assistant.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.service.AiResponseValidator;
import com.hotelhub.assistant.tool.HotelPolicyTool;
import com.hotelhub.assistant.tool.RoomDetailTool;
import com.hotelhub.assistant.tool.RoomSearchTool;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.common.exception.BusinessException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.retry.support.RetryTemplate;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GeminiToolCompatibilityTest {
    private static final String POLICY = "Thông tin chính sách dùng để kiểm tra luồng công cụ.";

    private enum StructuredProvider { ACCEPT, REJECT_INITIAL, INVALID_INITIAL_OUTPUT, REJECT_AFTER_TOOL, QUOTA_AFTER_TOOL }

    @Test
    void replaysTheGeminiThoughtSignatureWithTheToolResult() throws IOException {
        var requests = new LinkedBlockingQueue<JsonNode>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var request = new ObjectMapper().readTree(exchange.getRequestBody());
                requests.add(request);
                String part = request.findValue("functionResponse") == null
                        ? """
                          {"functionCall":{"name":"lookupCode","args":{}},"thoughtSignature":"dGVzdA=="}
                          """
                        : """
                          {"text":"HOTELHUB_TEST_CODE"}
                          """;
                byte[] body = """
                        {"modelVersion":"gemini-3.5-flash","candidates":[{"content":{"role":"model","parts":[%s]},"finishReason":"STOP"}],
                         "usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":5,"totalTokenCount":15}}
                        """.formatted(part).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            verifyRoundTrip(server.getAddress().getPort(), requests);
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @EnumSource(StructuredProvider.class)
    void sendsSchemaWithToolsAndFallsBackWithoutReplayingBusinessCalls(StructuredProvider behavior) throws IOException {
        var mapper = new ObjectMapper();
        var requests = new LinkedBlockingQueue<JsonNode>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var request = mapper.readTree(exchange.getRequestBody());
                requests.add(request);
                boolean afterTool = request.findValue("functionResponse") != null;
                boolean nativeMode = "application/json".equals(request.path("generationConfig").path("responseMimeType").asText());
                boolean rejected = nativeMode && switch (behavior) {
                    case ACCEPT, INVALID_INITIAL_OUTPUT, QUOTA_AFTER_TOOL -> false;
                    case REJECT_INITIAL -> !afterTool;
                    case REJECT_AFTER_TOOL -> afterTool;
                };
                String part;
                if (afterTool) {
                    part = mapper.createObjectNode().put("text", "{\"intent\":\"HOTEL_POLICY\",\"missingFields\":[]}").toString();
                } else if (nativeMode && behavior == StructuredProvider.INVALID_INITIAL_OUTPUT) {
                    part = """
                           {"text":"Not JSON"}
                           """;
                } else {
                    part = """
                           {"functionCall":{"name":"getHotelPolicy","args":{}},"thoughtSignature":"dGVzdA=="}
                           """;
                }
                String reply = rejected
                        ? """
                          {"error":{"code":400,"message":"Schema with functions is unsupported","status":"INVALID_ARGUMENT"}}
                          """
                        : """
                          {"modelVersion":"gemini-3.5-flash","candidates":[{"content":{"role":"model","parts":[%s]},"finishReason":"STOP"}],
                           "usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":5,"totalTokenCount":15}}
                          """.formatted(part);
                int status = rejected ? 400 : 200;
                if (behavior == StructuredProvider.QUOTA_AFTER_TOOL && afterTool) {
                    status = 429;
                    reply = """
                            {"error":{"code":429,"status":"RESOURCE_EXHAUSTED",
                            "message":"Generate content requests per day limit exceeded on Free Tier. Please retry in 12h58m44.336390976s."}}
                            """;
                }
                byte[] body = reply.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
        });

        server.start();
        var policy = mock(HotelPolicyTool.class);
        when(policy.getPolicy()).thenReturn(POLICY);
        var properties = new AiProperties(2000, 12, 10, 15, Duration.ofSeconds(8), Duration.ofSeconds(2), 1, 1, 6, true, 4000);
        var session = new ToolExecutor(mock(RoomSearchTool.class), mock(RoomDetailTool.class), policy, properties).newSession();
        var http = HttpOptions.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).timeout(2000)
                .retryOptions(HttpRetryOptions.builder().attempts(2).httpStatusCodes(500, 502, 503, 504).build()).build();
        try (var pool = Executors.newSingleThreadExecutor();
             var google = Client.builder().vertexAI(false).apiKey("synthetic-test-key").httpOptions(http).build()) {
            var model = GoogleGenAiChatModel.builder().genAiClient(google)
                    .defaultOptions(GoogleGenAiChatOptions.builder().model("gemini-3.5-flash").includeThoughts(true).build())
                    .retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();
            var validator = new AiResponseValidator(mapper);
            var client = new GeminiAiClient(ChatClient.create(model), pool, properties, validator, "gemini-3.5-flash", "");
            String answer = client.chat("Return JSON after using the tool.", List.of(), "What is the policy?", session);

            boolean retriesWithoutSchema = behavior == StructuredProvider.REJECT_INITIAL
                    || behavior == StructuredProvider.INVALID_INITIAL_OUTPUT;
            assertThat(requests).hasSize(retriesWithoutSchema ? 3 : 2);
            var first = requests.remove();
            assertThat(first.path("generationConfig").path("responseMimeType").asText()).isEqualTo("application/json");
            assertThat(first.path("generationConfig").path("thinkingConfig").path("includeThoughts").asText()).isEqualTo("false");
            assertThat(first.path("generationConfig").path("thinkingConfig").path("thinkingLevel").asText()).isEqualTo("LOW");
            assertThat(first.path("generationConfig").path("responseJsonSchema").path("properties").has("intent")).isTrue();
            assertThat(first.findValue("functionDeclarations").toString()).contains("getHotelPolicy");
            if (retriesWithoutSchema) {
                var retry = requests.remove();
                assertThat(retry.path("generationConfig").has("responseJsonSchema")).isFalse();
                assertThat(retry.path("generationConfig").path("thinkingConfig").path("includeThoughts").asText()).isEqualTo("false");
                assertThat(retry.findValue("functionDeclarations").toString()).contains("getHotelPolicy");
            }
            var followUp = requests.remove();
            assertThat(followUp.findValue("functionResponse").path("name").asText()).isEqualTo("getHotelPolicy");
            assertThat(followUp.findValue("thoughtSignature").asText()).isEqualTo("dGVzdA==");
            if (behavior == StructuredProvider.REJECT_AFTER_TOOL || behavior == StructuredProvider.QUOTA_AFTER_TOOL) {
                assertThat(answer).isNull();
            } else {
                assertThat(validator.validate(answer).orElseThrow().getIntent())
                        .isEqualTo(ChatIntent.HOTEL_POLICY);
            }
            assertThat(session.lastLookup().result().data()).isEqualTo(POLICY);
            verify(policy, times(1)).getPolicy();
            if (behavior == StructuredProvider.QUOTA_AFTER_TOOL) {
                assertThatExceptionOfType(BusinessException.class)
                        .isThrownBy(() -> client.chat("Test", List.of(), "Next question", session))
                        .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(AssistantErrorCode.AI_DAILY_QUOTA));
                assertThat(requests).isEmpty();
            }
        } finally {
            server.stop(0);
        }
    }

    private void verifyRoundTrip(int port, BlockingQueue<JsonNode> requests) {
        var http = HttpOptions.builder().baseUrl("http://127.0.0.1:" + port).timeout(2000).build();
        var tool = new ReadOnlyTool();
        try (var google = Client.builder().vertexAI(false).apiKey("synthetic-test-key").httpOptions(http).build()) {
            var model = GoogleGenAiChatModel.builder().genAiClient(google)
                    .defaultOptions(GoogleGenAiChatOptions.builder().model("gemini-3.5-flash").includeThoughts(true).build())
                    .retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();

            String answer = ChatClient.create(model).prompt()
                    .system("Use the configured tool.").user("Check the code.").tools(tool).call().content();

            assertThat(answer).isEqualTo("HOTELHUB_TEST_CODE");
            assertThat(tool.calls.get()).isEqualTo(1);
            assertThat(requests).hasSize(2);
            assertThat(requests.remove().findValue("functionDeclarations").get(0).path("name").asText()).isEqualTo("lookupCode");
            var replay = requests.remove();
            assertThat(replay.findValue("thoughtSignature").asText()).isEqualTo("dGVzdA==");
            assertThat(replay.findValue("functionResponse").path("name").asText()).isEqualTo("lookupCode");
        }
    }

    public static class ReadOnlyTool {
        private final AtomicInteger calls = new AtomicInteger();

        @Tool(description = "Returns a synthetic code for the compatibility check")
        public String lookupCode() {
            calls.incrementAndGet();
            return "HOTELHUB_TEST_CODE";
        }
    }
}
