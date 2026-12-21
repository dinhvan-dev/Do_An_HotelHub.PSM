package com.hotelhub.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.assistant.domain.ChatIntent;
import com.hotelhub.assistant.domain.ChatMissingField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AiResponseValidatorTest {
    private final AiResponseValidator validator = new AiResponseValidator(new ObjectMapper());

    @Test
    void acceptsKnownIntentAndMissingFields() {
        var answer = validator.validate("""
                {"intent":"SEARCH_ROOM","missingFields":["CHECK_IN_DATE","CHILDREN"]}
                """).orElseThrow();

        assertThat(answer.getIntent()).isEqualTo(ChatIntent.SEARCH_ROOM);
        assertThat(answer.getMissingFields()).containsExactly(ChatMissingField.CHECK_IN_DATE, ChatMissingField.CHILDREN);
    }

    @Test
    void acceptsPartialSearchCriteriaAndExplicitRemoval() {
        var result = validator.validate("""
                {"intent":"SEARCH_ROOM","missingFields":["CHILDREN"],
                 "searchUpdate":{"adults":2,"clearBudget":true,"bed":"DOUBLE","clearFields":["CHILDREN"]}}
                """).orElseThrow();
        assertThat(result.getSearchUpdate().getAdults()).isEqualTo(2);
        assertThat(result.getSearchUpdate().getClearFields()).containsExactly(ChatMissingField.CHILDREN);
        assertThat(result.getSearchUpdate().isClearBudget()).isTrue();
        assertThat(result.getSearchUpdate().getBed().name()).isEqualTo("DOUBLE");
    }

    @Test
    void acceptsOneFencedJsonObjectInTextMode() {
        assertThat(validator.validate("""
                ```json
                {"intent":"HOTEL_POLICY","missingFields":[]}
                ```
                """)).isPresent();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "null",
            " ",
            "Room is available",
            "{\"intent\":0,\"missingFields\":[]}",
            "{\"intent\":\"ROOM_SEARCH\",\"missingFields\":[]}",
            "{\"intent\":\"SEARCH_ROOM\"}",
            "{\"intent\":\"SEARCH_ROOM\",\"missingFields\":[\"PASSWORD\"]}",
            "{\"intent\":\"SEARCH_ROOM\",\"missingFields\":[\"ADULTS\",\"ADULTS\"]}",
            "{\"intent\":\"HOTEL_POLICY\",\"missingFields\":[\"ADULTS\"]}",
            "{\"intent\":\"SEARCH_ROOM\",\"missingFields\":[],\"actions\":[\"CONFIRM_BOOKING\"]}",
            "{\"intent\":\"GENERAL_CHAT\",\"intent\":\"SEARCH_ROOM\",\"missingFields\":[]}",
            "{\"intent\":\"GENERAL_CHAT\",\"missingFields\":[]} {}",
            "{\"intent\":\"SEARCH_ROOM\",\"missingFields\":[],\"searchUpdate\":{\"adults\":11}}",
            "{\"intent\":\"SEARCH_ROOM\",\"missingFields\":[],\"searchUpdate\":{\"checkInDate\":\"2027-02-30\"}}",
            "{\"intent\":\"SEARCH_ROOM\",\"missingFields\":[],\"searchUpdate\":{\"basePricePerNight\":999}}",
            "{\"intent\":\"SEARCH_ROOM\",\"missingFields\":[],\"searchUpdate\":{\"clearBudget\":\"true\"}}",
            "{\"intent\":\"GENERAL_CHAT\",\"missingFields\":[],\"searchUpdate\":{\"reset\":true}}"
    })
    void rejectsMalformedOrUnexpectedModelData(String raw) {
        assertThat(validator.validate(raw)).isEmpty();
    }
}
