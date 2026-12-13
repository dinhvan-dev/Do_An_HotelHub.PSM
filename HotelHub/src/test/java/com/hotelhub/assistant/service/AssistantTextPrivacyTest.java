package com.hotelhub.assistant.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantTextPrivacyTest {
    @Test
    void masksCommonContactAndCredentialFormatsAndPreservesBookingCriteria() {
        String message = """
                2 người lớn, 0 trẻ em, nhận 2027-01-18, trả 2027-01-20, ngân sách 1.500.000 VND.
                guest@example.test, +84 912 345 678, 0901234567
                CCCD: 012345678901, Hộ chiếu: SAMPLE9001, 4111 1111 1111 1111
                GEMINI_API_KEY=synthetic-key-marker; Bearer sample.token.value
                """;

        assertThat(AssistantTextPrivacy.redact(message))
                .contains("2 người lớn, 0 trẻ em, nhận 2027-01-18, trả 2027-01-20, ngân sách 1.500.000 VND.")
                .doesNotContain("guest@example.test", "+84 912 345 678", "0901234567", "012345678901",
                        "SAMPLE9001", "4111 1111 1111 1111", "synthetic-key-marker", "sample.token.value");
    }
}
