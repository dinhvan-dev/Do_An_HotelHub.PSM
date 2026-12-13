package com.hotelhub.assistant.dto.response;

import com.hotelhub.assistant.domain.ChatActionType;
import com.hotelhub.assistant.dto.request.BookingDraftRequest;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ChatActionResponse {
    private ChatActionType type;
    private String label;
    private BookingDraftRequest payload;
}
