package vn.tsolve.review.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Strict boolean deserialization for ApproveRequest.useForWholeCompany (STORY-016, AC-016.4, AC-016.7, E4). */
class StrictBooleanDeserializerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    record Payload(
            @JsonDeserialize(using = StrictBooleanDeserializer.class)
            Boolean useForWholeCompany) {}

    @Test
    void acceptsTrueFalseNullAndAbsent_AC_016_4_E4() throws Exception {
        assertThat(mapper.readValue("{\"useForWholeCompany\":true}", Payload.class)
                        .useForWholeCompany())
                .isTrue();
        assertThat(mapper.readValue("{\"useForWholeCompany\":false}", Payload.class)
                        .useForWholeCompany())
                .isFalse();
        assertThat(mapper.readValue("{\"useForWholeCompany\":null}", Payload.class)
                        .useForWholeCompany())
                .isNull();
        assertThat(mapper.readValue("{}", Payload.class).useForWholeCompany()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"true\"", "\"false\"", "1", "0", "[]", "{}"})
    void rejectsNonBooleanJsonTokens_AC_016_7_E4(String rawValue) {
        String json = "{\"useForWholeCompany\":" + rawValue + "}";
        assertThatThrownBy(() -> mapper.readValue(json, Payload.class)).isInstanceOf(MismatchedInputException.class);
    }
}
