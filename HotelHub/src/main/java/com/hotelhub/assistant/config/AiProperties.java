package com.hotelhub.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties("hotelhub.assistant")
public record AiProperties(@DefaultValue("2000") int maxMessageLength,
                           @DefaultValue("12") int historyLimit,
                           @DefaultValue("10") int requestsPerMinute,
                           @DefaultValue("15") int draftTtlMinutes,
                           @DefaultValue("45s") Duration requestTimeout,
                           @DefaultValue("18s") Duration providerTimeout,
                           @DefaultValue("2") int providerMaxAttempts,
                           @DefaultValue("8") int maxConcurrentRequests,
                           @DefaultValue("6") int maxToolCalls,
                           @DefaultValue("false") boolean nativeStructuredOutput,
                           @DefaultValue("4000") int historyMaxChars) {
    public AiProperties {
        if (maxMessageLength < 1 || maxMessageLength > 10000 || historyLimit < 2 || historyLimit > 40
                || historyLimit % 2 != 0 || historyMaxChars < 256 || historyMaxChars > 16000
                || requestsPerMinute < 1 || draftTtlMinutes < 1 || draftTtlMinutes > 60) {
            throw new IllegalArgumentException("Invalid hotelhub.assistant configuration");
        }
        if (requestTimeout == null || requestTimeout.compareTo(Duration.ofSeconds(55)) > 0
                || providerTimeout == null || providerTimeout.compareTo(Duration.ofMillis(1)) < 0
                || providerTimeout.compareTo(requestTimeout) >= 0) {
            throw new IllegalArgumentException("Assistant timeouts require 1ms <= provider-timeout < request-timeout <= 55s");
        }
        if (providerMaxAttempts < 1 || providerMaxAttempts > 3 || maxConcurrentRequests < 1
                || maxConcurrentRequests > 64 || maxToolCalls < 1 || maxToolCalls > 20) {
            throw new IllegalArgumentException("Invalid assistant attempts, concurrency or tool call limit");
        }
    }
}
