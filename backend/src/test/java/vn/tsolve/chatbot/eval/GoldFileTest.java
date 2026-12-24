package vn.tsolve.chatbot.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.chatbot.eval.GoldFile.Kind;
import vn.tsolve.chatbot.eval.GoldFile.Source;

class GoldFileTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String VALID = """
            {"question":"  How do I reconnect?  ","expected":[{"kind":"TICKET","id":"%s"}],"groups":{"team":"IT"}}
            """.formatted(ID);

    @TempDir
    Path directory;

    @Test
    void parsesLinesAndGroups_AC_015_2() throws Exception {
        Path file = Files.writeString(directory.resolve("gold.jsonl"), "\n" + VALID + "\n" + VALID);
        var lines = GoldFile.parse(file);

        assertThat(lines).hasSize(2);
        assertThat(lines.getFirst().line()).isEqualTo(2);
        assertThat(lines.getFirst().question()).isEqualTo("  How do I reconnect?  ");
        assertThat(lines.getFirst().expected()).containsExactly(new Source(Kind.TICKET, ID));
        assertThat(lines.getFirst().groups()).isEqualTo(Map.of("team", "IT"));
        assertThat(lines.getLast().line()).isEqualTo(4);
    }

    @Test
    void acceptsByteOrderMark_AC_015_2() throws Exception {
        Path file = Files.writeString(directory.resolve("bom.jsonl"), "﻿" + VALID);

        assertThat(GoldFile.parse(file)).hasSize(1);
    }

    static Stream<Arguments> invalidLines() {
        return Stream.of(
                Arguments.of("malformed JSON", "{private text"),
                Arguments.of("trailing token", VALID.strip() + " {}"),
                Arguments.of("not an object", "[1]"),
                Arguments.of("blank question", VALID.replace("  How do I reconnect?  ", " ")),
                Arguments.of("question too long", VALID.replace("  How do I reconnect?  ", "x".repeat(1001))),
                Arguments.of("question not text", VALID.replace("\"  How do I reconnect?  \"", "123")),
                Arguments.of("unknown kind", VALID.replace("\"TICKET\"", "\"UNKNOWN_SECRET\"")),
                Arguments.of("id not a UUID", VALID.replace(ID.toString(), "not-a-uuid")),
                Arguments.of("id not canonical", VALID.replace(ID.toString(), "0-0-0-0-1")),
                Arguments.of("id not text", VALID.replace("\"" + ID + "\"", "1")),
                Arguments.of("group value number", VALID.replace("\"IT\"", "42")),
                Arguments.of("group value null", VALID.replace("\"IT\"", "null")),
                Arguments.of("group value object", VALID.replace("\"team\":\"IT\"", "\"team\":{}")),
                Arguments.of("expected empty", VALID.replaceFirst("\\[.*?\\]", "[]")),
                Arguments.of("expected not an array", VALID.replaceFirst("\\[.*?\\]", "1")),
                Arguments.of("groups not an object", VALID.replace("{\"team\":\"IT\"}", "null")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLines")
    void rejectsInvalidLineByNumberOnly_AC_015_5(String name, String invalid) throws Exception {
        Path file = Files.writeString(directory.resolve("invalid.jsonl"), VALID + "\n" + invalid);
        assertThatThrownBy(() -> GoldFile.parse(file))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("line 3: ")
                .hasMessageNotContaining(invalid.strip())
                .hasMessageNotContaining("How do I reconnect?")
                .hasNoCause();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \n\n"})
    void rejectsEmptyFile_AC_015_5(String content) throws Exception {
        Path file = Files.writeString(directory.resolve("empty.jsonl"), content);
        assertThatThrownBy(() -> GoldFile.parse(file))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void exampleFileIsValid_AC_015_8() throws Exception {
        var lines = GoldFile.parse(Path.of("rag-eval", "gold.example.jsonl"));
        assertThat(lines).hasSizeGreaterThanOrEqualTo(3);
        assertThat(lines.stream().flatMap(line -> line.expected().stream()).map(Source::kind))
                .contains(Kind.TICKET, Kind.WIKI);
        assertThat(lines).anyMatch(line -> !line.groups().isEmpty());
    }
}
