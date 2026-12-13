package com.hotelhub.assistant.client;

import com.hotelhub.assistant.tool.ToolExecutor;
import org.springframework.ai.chat.messages.Message;

import java.util.List;

public interface AiClient {
    String chat(String systemPrompt, List<Message> history, String message, ToolExecutor.Session session);
}
