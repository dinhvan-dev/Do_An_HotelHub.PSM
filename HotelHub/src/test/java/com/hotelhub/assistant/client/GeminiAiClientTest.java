package com.hotelhub.assistant.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.errors.ApiException;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.service.AiResponseValidator;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class GeminiAiClientTest {
    private static final String DAILY_LIMIT = """
            Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests,
            limit: 20, model: gemini-3.6-flash, description: Generate content requests per day limit exceeded on Free Tier.
            Please retry in 12h58m44.336390976s.
            """;
    private final ChatClient chatClient = mock(ChatClient.class);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @AfterEach
    void shutDownWorker() {
        executor.shutdownNow();
    }

    @ParameterizedTest
    @CsvSource({"403, AI_UNAVAILABLE", "429, AI_BUSY", "504, AI_TIMEOUT"})
    void classifiesProviderFailureWithoutExposingItsBody(int status, AssistantErrorCode expected, CapturedOutput output) {
        when(chatClient.prompt()).thenThrow(new IllegalStateException(
                new ApiException(status, "PROVIDER_ERROR", "provider details")));
        BusinessException error = catchThrowableOfType(this::chat, BusinessException.class);

        assertThat(error.getErrorCode()).isEqualTo(expected);
        assertThat(error.getMessage()).isEqualTo(expected.getMessage());
        assertThat(error.getCause()).isNull();
        assertThat(output.getAll()).contains("providerStatus=" + status).doesNotContain("provider details");
    }

    @Test
    void stopsSubmittingCallsAfterDailyQuotaExhaustion(CapturedOutput output) {
        var client = client();
        var session = mock(ToolExecutor.Session.class);
        when(session.callbacks()).thenReturn(new ToolCallback[0]);
        when(chatClient.prompt()).thenThrow(new RuntimeException("Failed to generate content",
                new ApiException(429, "RESOURCE_EXHAUSTED", DAILY_LIMIT)));

        for (int attempt = 0; attempt < 2; attempt++) {
            var error = catchThrowableOfType(() -> client.chat("Test", List.of(), "Test", session), BusinessException.class);
            assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.AI_DAILY_QUOTA);
            assertThat(error.getMessage()).contains("Xem hạng phòng").doesNotContain("gemini");
        }
        verify(chatClient).prompt();
        assertThat(output.getAll()).contains("providerStatus=429").doesNotContain("generativelanguage.googleapis.com");
    }

    @Test
    void pausesOnlyForTheReportedDailyRetryWindow() {
        var quota = new GeminiDailyQuota();
        var now = Instant.parse("2026-12-13T18:00:00Z");
        assertThat(quota.recordIfDaily("Requests per minute exceeded. Please retry in 4.2s.", now)).isFalse();
        assertThat(quota.exhausted(now)).isFalse();
        assertThat(quota.recordIfDaily("Requests per day exceeded", now)).isTrue();
        assertThat(quota.exhausted(now)).isFalse();

        assertThat(quota.recordIfDaily(DAILY_LIMIT, now)).isTrue();
        var retryAt = now.plus(Duration.parse("PT12H58M44.336390976S"));
        assertThat(quota.exhausted(retryAt.minusNanos(1))).isTrue();
        assertThat(quota.exhausted(retryAt)).isFalse();
    }

    @Test
    void doesNotReturnAnEarlierLookupIfTheSearchFailedBeforeQuotaExhaustion() {
        var session = mock(ToolExecutor.Session.class);
        when(session.callbacks()).thenReturn(new ToolCallback[0]);
        when(session.lastSearch()).thenReturn(new ToolExecutor.Result<>(ToolExecutor.Status.UNAVAILABLE, null, 9015, "Error"));
        when(session.lastLookup()).thenReturn(new ToolExecutor.Lookup(ChatIntent.HOTEL_POLICY,
                new ToolExecutor.Result<>(ToolExecutor.Status.SUCCESS, "Old result", null, null)));
        when(chatClient.prompt()).thenThrow(new ApiException(429, "RESOURCE_EXHAUSTED", DAILY_LIMIT));

        var error = catchThrowableOfType(() -> chat(session), BusinessException.class);
        assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.AI_DAILY_QUOTA);
    }

    @Test
    void cancelsAProviderCallThatExceedsTheTurnDeadline() throws InterruptedException {
        CountDownLatch interrupted = new CountDownLatch(1);
        when(chatClient.prompt()).thenAnswer(invocation -> {
            try {
                Thread.sleep(Duration.ofSeconds(10));
            } catch (InterruptedException e) {
                interrupted.countDown();
                throw e;
            }
            return null;
        });

        BusinessException error = catchThrowableOfType(this::chat, BusinessException.class);

        assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.AI_TIMEOUT);
        assertThat(interrupted.await(1, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void reportsCapacityWhenExecutorRejectsTheCall() {
        executor.shutdownNow();

        BusinessException error = catchThrowableOfType(this::chat, BusinessException.class);

        assertThat(error.getErrorCode()).isEqualTo(AssistantErrorCode.AI_BUSY);
    }

    @ParameterizedTest
    @CsvSource({"504, GATEWAY_TIMEOUT", "429, RESOURCE_EXHAUSTED"})
    void letsTheAssemblerUseACompletedSearchWhenTheProviderFollowUpFails(int status, String reason) {
        var session = mock(ToolExecutor.Session.class);
        when(session.callbacks()).thenReturn(new ToolCallback[0]);
        when(session.lastAppliedSearch()).thenReturn(new RoomSearchRequest());
        when(session.lastSearch()).thenReturn(new ToolExecutor.Result<>(ToolExecutor.Status.EMPTY, List.of(), null, null));
        when(chatClient.prompt()).thenThrow(new ApiException(status, reason, "test-provider-failure"));

        assertThat(chat(session)).isNull();
    }

    private void chat() {
        var session = mock(ToolExecutor.Session.class);
        when(session.callbacks()).thenReturn(new ToolCallback[0]);
        chat(session);
    }

    private String chat(ToolExecutor.Session session) {
        return client().chat("Test prompt", List.of(), "Test", session);
    }

    private GeminiAiClient client() {
        var properties = new AiProperties(2000, 12, 10, 15,
                Duration.ofMillis(500), Duration.ofMillis(100), 1, 1, 6, false, 4000);
        return new GeminiAiClient(chatClient, executor, properties, new AiResponseValidator(new ObjectMapper()), "", "");
    }
}
