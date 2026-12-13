package com.hotelhub.assistant.service;

import com.hotelhub.assistant.dto.request.ChatRequest;
import com.hotelhub.assistant.dto.response.ChatResponse;

public interface AssistantService {
    ChatResponse chat(String ownerId, ChatRequest request);
    void deleteConversation(String ownerId,String conversationId);
    void checkRate(String ownerId);
}
