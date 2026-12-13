package com.hotelhub.assistant.tool;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class HotelPolicyTool {
    private final String policy;
    public HotelPolicyTool(@Value("${hotelhub.assistant.policy-location:classpath:prompts/hotelhub-policies.txt}")
                           Resource resource) throws IOException {
        this.policy = resource.getContentAsString(StandardCharsets.UTF_8).strip();
        if (policy.isBlank()) {
            throw new IllegalStateException("The HotelHub policy resource is empty");
        }
    }
    public String getPolicy() { return policy; }
}
