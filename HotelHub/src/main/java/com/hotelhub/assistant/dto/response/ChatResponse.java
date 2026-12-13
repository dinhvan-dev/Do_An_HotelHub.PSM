package com.hotelhub.assistant.dto.response;

import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.ChatMissingField;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ChatResponse {
    private String conversationId;
    private String message;
    private ChatIntent intent;
    private List<RoomRecommendationResponse> rooms;
    private List<ChatActionResponse> actions;
    private List<String> suggestedQuestions;
    private List<ChatMissingField> missingFields;
}
