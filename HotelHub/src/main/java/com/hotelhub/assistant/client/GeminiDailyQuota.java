package com.hotelhub.assistant.client;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

/** Per Gemini client. Only an explicit daily limit with a retry delay may pause subsequent calls. */
final class GeminiDailyQuota {
    // The SDK exposes Google's "Please retry in 12h58m44.336390976s" hint as part of the message.
    private static final Pattern RETRY_DELAY = Pattern.compile(
            "please retry in ((?:\\d{1,2}h)?(?:\\d{1,2}m)?\\d{1,5}(?:\\.\\d{1,9})?s)\\b");
    private volatile Instant retryAt = Instant.MIN;

    boolean exhausted(Instant now) {
        return now.isBefore(retryAt);
    }

    boolean recordIfDaily(String message, Instant now) {
        if (message == null) return false;
        String detail = message.toLowerCase(Locale.ROOT);
        if (!detail.contains("requests per day") && !detail.contains("requestsperday")) return false;

        var hint = RETRY_DELAY.matcher(detail);
        if (hint.find()) {
            var delay = Duration.parse("PT" + hint.group(1));
            if (delay.compareTo(Duration.ofHours(25)) <= 0) {
                retryAt = now.plus(delay);
            }
        }
        return true;
    }
}
