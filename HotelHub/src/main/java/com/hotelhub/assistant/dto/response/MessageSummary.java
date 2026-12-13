package com.hotelhub.assistant.dto.response;

import com.hotelhub.assistant.domain.MessageRole;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class MessageSummary {
    private Long id;
    private MessageRole role;
    private String content;
    private Instant createdAt;
}
