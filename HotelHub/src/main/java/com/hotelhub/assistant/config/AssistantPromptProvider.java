package com.hotelhub.assistant.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;

@Component
public class AssistantPromptProvider {
    private static final ZoneId HOTEL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final String instructions;

    public AssistantPromptProvider(@Value("${hotelhub.assistant.prompt-location:classpath:prompts/hotelhub-assistant.txt}")
                                   Resource prompt) throws IOException {
        instructions = prompt.getContentAsString(StandardCharsets.UTF_8).strip();
        if (instructions.isBlank()) {
            throw new IllegalStateException("The HotelHub assistant system prompt is empty");
        }
    }

    public String currentSystemPrompt() {
        return instructions + "\n\nNgày hiện tại theo giờ Việt Nam là " + LocalDate.now(HOTEL_ZONE) + ".";
    }
}
