package com.hotelhub.assistant.client;

import com.google.genai.errors.ApiException;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.dto.response.AiStructuredResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.service.AiResponseValidator;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.common.GoogleGenAiThinkingLevel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InterruptedIOException;
import java.net.http.HttpTimeoutException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@Slf4j
public class GeminiAiClient implements AiClient {
    private final ChatClient client;
    private final ExecutorService executor;
    private final AiProperties properties;
    private final AiResponseValidator validator;
    private final boolean useFlashThinkingDefault;
    private final GeminiDailyQuota dailyQuota = new GeminiDailyQuota();

    public GeminiAiClient(@Qualifier("assistantChatClient") ChatClient client,
                          @Qualifier("assistantAiExecutor") ExecutorService executor, AiProperties properties,
                          AiResponseValidator validator,
                          @Value("${spring.ai.google.genai.chat.options.model:}") String model,
                          @Value("${spring.ai.google.genai.chat.options.thinking-level:}") String thinkingLevel) {
        this.client = client;
        this.executor = executor;
        this.properties = properties;
        this.validator = validator;
        this.useFlashThinkingDefault = thinkingLevel.isBlank()
                && (model.equals("gemini-3.5-flash") || model.equals("models/gemini-3.5-flash"));
    }

    @Override
    public String chat(String systemPrompt, List<Message> history, String message, ToolExecutor.Session session) {
        if (dailyQuota.exhausted(Instant.now())) {
            throw new BusinessException(AssistantErrorCode.AI_DAILY_QUOTA);
        }
        String callId = UUID.randomUUID().toString();
        long started = System.nanoTime();
        Future<String> task;
        try {
            task = executor.submit(() -> send(callId, systemPrompt, history, message, session));
        } catch (RejectedExecutionException e) {
            throw failure(callId, started, AssistantErrorCode.AI_BUSY, "capacity", null);
        }

        try {
            String answer = task.get(properties.requestTimeout().toNanos(), TimeUnit.NANOSECONDS);
            log.info("Assistant Gemini completed callId={} durationMs={} toolStarted={}", callId,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), session.hasToolCalls());
            return answer;
        } catch (TimeoutException e) {
            task.cancel(true);
            throw failure(callId, started, AssistantErrorCode.AI_TIMEOUT, "deadline", null);
        } catch (InterruptedException e) {
            task.cancel(true);
            Thread.currentThread().interrupt();
            throw failure(callId, started, AssistantErrorCode.AI_BUSY, "interrupted", null);
        } catch (ExecutionException e) {
            BusinessException failure = providerFailure(callId, started, e.getCause());
            var code = failure.getErrorCode();
            if ((code == AssistantErrorCode.AI_TIMEOUT || code == AssistantErrorCode.AI_BUSY
                    || code == AssistantErrorCode.AI_DAILY_QUOTA) && hasCompletedResult(session)) {
                // The follow-up failed. Let the assembler use this turn's HotelHub result without replaying tools.
                log.info("Assistant Gemini using completed tool result callId={} code={}", callId, code);
                return null;
            }
            throw failure;
        }
    }

    private boolean hasCompletedResult(ToolExecutor.Session session) {
        // Match the response assembler's precedence. An earlier lookup cannot replace a failed search.
        var result = session.lastSearch();
        if (result != null) {
            return session.lastAppliedSearch() != null && usable(result);
        }
        var lookup = session.lastLookup();
        return lookup != null && usable(lookup.result());
    }

    private boolean usable(ToolExecutor.Result<?> result) {
        return result.status() == ToolExecutor.Status.SUCCESS || result.status() == ToolExecutor.Status.EMPTY;
    }

    private String send(String callId, String systemPrompt, List<Message> history, String message,
                        ToolExecutor.Session session) {
        var tools = session.callbacks();
        if (properties.nativeStructuredOutput()) {
            Integer status = null;
            try {
                String answer = request(systemPrompt, history, message, tools).options(options()
                        .responseMimeType("application/json")
                        .responseSchema(AiStructuredResponse.SCHEMA)
                        .build()).call().content();
                if (session.hasToolCalls() || validator.validate(answer).isPresent()) {
                    return answer;
                }
            } catch (RuntimeException failure) {
                status = rejectedStructuredRequest(failure);
                if (status == null || Thread.currentThread().isInterrupted()) {
                    throw failure;
                }
            }
            boolean toolStarted = session.hasToolCalls();
            log.info("Assistant Gemini structured fallback callId={} providerStatus={} toolStarted={}",
                    callId, status, toolStarted);
            // A rejected follow-up can still leave usable results for the assembler. Never replay its tools.
            if (toolStarted) {
                return null;
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new BusinessException(AssistantErrorCode.AI_TIMEOUT);
            }
        }
        return request(systemPrompt, history, message, tools).options(options().build()).call().content();
    }

    private GoogleGenAiChatOptions.Builder options() {
        // Spring AI 1.1.x expects a function-call turn to contain only function-call parts.
        var options = GoogleGenAiChatOptions.builder().includeThoughts(false);
        if (useFlashThinkingDefault) {
            options.thinkingLevel(GoogleGenAiThinkingLevel.LOW);
        }
        return options;
    }

    private ChatClient.ChatClientRequestSpec request(String systemPrompt, List<Message> history, String message,
                                                       ToolCallback[] tools) {
        return client.prompt().system(systemPrompt).messages(history).user(message).toolCallbacks(tools);
    }

    private Integer rejectedStructuredRequest(Throwable cause) {
        for (int depth = 0; cause != null && depth < 16; depth++, cause = cause.getCause()) {
            if (cause instanceof ApiException apiError) {
                return switch (apiError.code()) {
                    case 400, 415, 422 -> apiError.code();
                    default -> null;
                };
            }
        }
        return null;
    }

    private BusinessException providerFailure(String callId, long started, Throwable cause) {
        for (int depth = 0; cause != null && depth < 16; depth++, cause = cause.getCause()) {
            if (cause instanceof ApiException apiError) {
                int status = apiError.code();
                if (status == 429 && dailyQuota.recordIfDaily(apiError.message(), Instant.now())) {
                    return failure(callId, started, AssistantErrorCode.AI_DAILY_QUOTA, "daily-quota", status);
                }
                return switch (status) {
                    case 408, 504 -> failure(callId, started, AssistantErrorCode.AI_TIMEOUT, "provider-timeout", status);
                    case 429, 503 -> failure(callId, started, AssistantErrorCode.AI_BUSY, "provider-busy", status);
                    case 401, 403 -> failure(callId, started, AssistantErrorCode.AI_UNAVAILABLE, "provider-auth", status);
                    case 404 -> failure(callId, started, AssistantErrorCode.AI_UNAVAILABLE, "model-not-found", status);
                    default -> failure(callId, started, AssistantErrorCode.AI_UNAVAILABLE, "provider-response", status);
                };
            }
            if (cause instanceof InterruptedIOException || cause instanceof HttpTimeoutException) {
                return failure(callId, started, AssistantErrorCode.AI_TIMEOUT, "provider-timeout", null);
            }
            if (cause instanceof BusinessException business
                    && (business.getErrorCode() == AssistantErrorCode.TOOL_LIMIT
                    || business.getErrorCode() == AssistantErrorCode.AI_TIMEOUT)) {
                return failure(callId, started, (AssistantErrorCode) business.getErrorCode(), "tool-execution", null);
            }
        }
        return failure(callId, started, AssistantErrorCode.AI_UNAVAILABLE, "provider-call", null);
    }

    private BusinessException failure(String callId, long started, AssistantErrorCode code, String reason, Integer status) {
        // Provider exception messages can contain request details. Keep logs and responses to safe metadata.
        log.warn("Assistant Gemini call failed callId={} durationMs={} code={} reason={} providerStatus={}",
                callId, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), code.name(), reason, status);
        return new BusinessException(code);
    }
}
