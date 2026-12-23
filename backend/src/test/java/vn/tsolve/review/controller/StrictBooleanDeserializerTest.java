package vn.tsolve.review.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Strict boolean deserialization for ApproveRequest.useForWholeCompany (STORY-016, AC-016.4, AC-016.7, E4). */
class StrictBooleanDeserializerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    record Payload(
            @JsonDeserialize(using = StrictBooleanDeserializer.class)
            Boolean useForWholeCompany) {}

    @ParameterizedTest
    @MethodSource("acceptedPayloads")
    void acceptsTrueFalseNullAndAbsent_AC_016_4_E4(String json, Boolean expected) throws Exception {
        assertThat(mapper.readValue(json, Payload.class).useForWholeCompany()).isEqualTo(expected);
    }

    private static Stream<Arguments> acceptedPayloads() {
        return Stream.of(
                Arguments.of("{\"useForWholeCompany\":true}", Boolean.TRUE),
                Arguments.of("{\"useForWholeCompany\":false}", Boolean.FALSE),
                Arguments.of("{\"useForWholeCompany\":null}", null),
                Arguments.of("{}", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"true\"", "\"false\"", "1", "0", "[]", "{}"})
    void rejectsNonBooleanJsonTokens_AC_016_7_E4(String rawValue) {
        String json = "{\"useForWholeCompany\":" + rawValue + "}";
        assertThatThrownBy(() -> mapper.readValue(json, Payload.class)).isInstanceOf(MismatchedInputException.class);
    }
}
