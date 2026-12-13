package com.hotelhub.assistant.service;

import java.util.regex.Pattern;

final class AssistantTextPrivacy {
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)\\b[A-Z0-9._%+-]{1,64}@[A-Z0-9.-]{1,190}\\.[A-Z]{2,24}\\b");
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+84|0084|84|0)(?:[ .-]?\\d){9}(?!\\d|[.,]\\d)");
    private static final Pattern LONG_NUMBER = Pattern.compile(
            "(?<![\\d.,])(?:\\d{12,19}|(?:\\d{4}[ -]){3}\\d{4})(?!\\d|[.,]\\d)");
    private static final Pattern LABELLED_PRIVATE_VALUE = Pattern.compile(
            "(?iu)(\\b(?:gemini_api_key|api[_ -]?key|cccd|cmnd|passport|hộ chiếu)\\s*[:=]\\s*)[^\\s,;]{4,}");
    private static final Pattern AUTH_TOKEN = Pattern.compile("(?i)(\\bbearer\\s+)[A-Z0-9._~+/-]{8,}=*");
    private static final String REDACTED = "[ẩn]";

    private AssistantTextPrivacy() {}

    static String redact(String text) {
        String safe = LABELLED_PRIVATE_VALUE.matcher(text).replaceAll("$1" + REDACTED);
        safe = AUTH_TOKEN.matcher(safe).replaceAll("$1" + REDACTED);
        safe = EMAIL.matcher(safe).replaceAll(REDACTED);
        safe = LONG_NUMBER.matcher(safe).replaceAll(REDACTED);
        return PHONE.matcher(safe).replaceAll(REDACTED);
    }
}
