package com.hotelhub.assistant.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {
    @Bean
    public ChatClient assistantChatClient(ChatClient.Builder builder) {
        return builder.build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "spring.ai.google.genai", name = "vertex-ai", havingValue = "false", matchIfMissing = true)
    public Client assistantGoogleGenAiClient(AiProperties properties,
                                              @Value("${spring.ai.google.genai.api-key:}") String apiKey) {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("Configure GEMINI_API_KEY for the HotelHub assistant");
        }
        var retry = HttpRetryOptions.builder()
                .attempts(properties.providerMaxAttempts())
                .initialDelay(0.25)
                .maxDelay(1.0)
                .httpStatusCodes(500, 502, 503, 504)
                .build();
        var httpOptions = HttpOptions.builder()
                .timeout(Math.toIntExact(properties.providerTimeout().toMillis()))
                .retryOptions(retry)
                .build();
        return Client.builder().vertexAI(false).apiKey(apiKey).httpOptions(httpOptions).build();
    }

    @Bean(defaultCandidate = false, destroyMethod = "shutdownNow")
    public ExecutorService assistantAiExecutor(AiProperties properties) {
        int workers = properties.maxConcurrentRequests();
        return new ThreadPoolExecutor(workers, workers, 0, TimeUnit.MILLISECONDS, new SynchronousQueue<>(),
                Thread.ofPlatform().name("hotelhub-assistant-", 1).factory());
    }
}
