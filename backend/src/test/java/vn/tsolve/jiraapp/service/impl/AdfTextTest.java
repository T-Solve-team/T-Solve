package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class AdfTextTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void putsBlocksOnTheirOwnLinesAndDropsTheTrailingBreaks_AC_005_7() throws Exception {
        String adf = """
                {"type": "doc", "version": 1, "content": [
                  {"type": "paragraph", "content": [{"type": "text", "text": "Reconnect fails."},
                                                    {"type": "hardBreak"}, {"type": "text", "text": "Every hour."}]},
                  {"type": "bulletList", "content": [
                    {"type": "listItem", "content": [{"type": "paragraph", "content": [{"type": "text", "text": "A"}]}]}]}]}
                """;

        assertThat(AdfText.issueText(json.readTree(adf))).isEqualTo("Reconnect fails.\nEvery hour.\nA");
    }

    static Stream<Arguments> otherDescriptions() {
        return Stream.of(
                Arguments.of(null, ""),
                Arguments.of(NullNode.getInstance(), ""),
                Arguments.of(MissingNode.getInstance(), ""),
                Arguments.of(TextNode.valueOf("Reconnect fails.\n\n"), "Reconnect fails."));
    }

    @ParameterizedTest
    @MethodSource("otherDescriptions")
    void readsNothingFromAMissingDescriptionAndAPlainTextOneAsItIs_AC_005_7(JsonNode description, String text) {
        assertThat(AdfText.issueText(description)).isEqualTo(text);
    }
}
