package com.hotelhub.assistant.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.assistant.config.AiConfig;
import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.config.AssistantPromptProvider;
import com.hotelhub.assistant.service.AiResponseValidator;
import com.hotelhub.assistant.tool.HotelPolicyTool;
import com.hotelhub.assistant.tool.RoomDetailTool;
import com.hotelhub.assistant.tool.RoomSearchTool;
import com.hotelhub.assistant.tool.ToolExecutor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.core.io.ClassPathResource;
import org.springframework.retry.support.RetryTemplate;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Explicit opt-in only. Never forward a guest conversation or the live room catalog.
@EnabledIfEnvironmentVariable(named = "RUN_GEMINI_LIVE", matches = "true")
class GeminiLiveIT {
    @Test
    void callsHotelPolicyWithSyntheticData() throws Exception {
        var config = new AiConfig();
        var props = new AiProperties(2000, 12, 10, 15, Duration.ofSeconds(25), Duration.ofSeconds(18),
                1, 1, 6, false, 4000);
        var policy = mock(HotelPolicyTool.class);
        when(policy.getPolicy()).thenReturn("Nhận phòng từ 14:00, trả phòng trước 12:00.");
        var session = new ToolExecutor(mock(RoomSearchTool.class), mock(RoomDetailTool.class), policy, props).newSession();
        var name = System.getenv("GEMINI_MODEL");
        var prompt = new AssistantPromptProvider(new ClassPathResource("prompts/hotelhub-assistant.txt"));
        try (var pool = config.assistantAiExecutor(props);
             var google = config.assistantGoogleGenAiClient(props, System.getenv("GEMINI_API_KEY"))) {
            var model = GoogleGenAiChatModel.builder().genAiClient(google)
                    .defaultOptions(GoogleGenAiChatOptions.builder().model(name).temperature(0.3).build())
                    .retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();
            var client = new GeminiAiClient(ChatClient.create(model), pool, props,
                    new AiResponseValidator(new ObjectMapper().findAndRegisterModules()), name, "");
            client.chat(prompt.currentSystemPrompt(), List.of(), "Theo chính sách resort tôi cần trả phòng trước mấy giờ?", session);
            assertThat(session.lastLookup()).isNotNull();
            assertThat(session.lastLookup().result().data()).isEqualTo(policy.getPolicy());
        }
    }
}
