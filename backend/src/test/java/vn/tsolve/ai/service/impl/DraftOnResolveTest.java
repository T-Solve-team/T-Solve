package vn.tsolve.ai.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.ai.client.ChatMessage;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.ai.dto.IssueContent;
import vn.tsolve.ai.dto.ResolveOutcome;
import vn.tsolve.ai.dto.SolutionDraft;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.ai.service.SimilarSolutions;
import vn.tsolve.ai.service.SolutionAiService;

@ExtendWith(OutputCaptureExtension.class)
class DraftOnResolveTest {

    private static final IssueContent ISSUE =
            new IssueContent("Outage", "Service stopped", List.of("Investigating", "Restarted"));
    private static final String VALID_ANSWER = """
            {"symptoms":"Service stopped","rootCause":"","resolutionSteps":"Restarted the service",
             "workaround":"","scopeOfApplicability":""}
            """;

    @ParameterizedTest
    @MethodSource("resolvedByPersonDrafts")
    void AC_006_1_AC_006_4_resolvedByPersonReturnsAiOrFallbackDraft(Supplier<String> answer, SolutionDraft expected) {
        StubLlmClient client = new StubLlmClient(answer);

        assertThat(service(client).draftOnResolve(ISSUE, ResolveOutcome.RESOLVED_BY_PERSON))
                .contains(expected);
        assertThat(client.calls).isEqualTo(1);
    }

    private static Stream<Arguments> resolvedByPersonDrafts() {
        return Stream.of(
                resolvedCase(
                        () -> VALID_ANSWER,
                        new SolutionDraft(
                                new SolutionSections("Service stopped", "", "Restarted the service", "", ""), true)),
                resolvedCase(
                        () -> {
                            throw new AiUnavailableException();
                        },
                        new SolutionDraft(new SolutionSections("Service stopped", "", "Restarted", "", ""), false)));
    }

    private static Arguments resolvedCase(Supplier<String> answer, SolutionDraft expected) {
        return Arguments.of(answer, expected);
    }

    @ParameterizedTest
    @EnumSource(
            value = ResolveOutcome.class,
            names = {"SOLVED_AUTOMATICALLY", "CLOSED_NO_RESPONSE", "CONFIRMED_DUPLICATE"})
    void AC_006_2_noDraftOutcomesSkipTheLlmAndLogging(ResolveOutcome outcome, CapturedOutput output) {
        StubLlmClient client = new StubLlmClient(() -> VALID_ANSWER);
        SolutionAiService service = service(client);
        String outputBeforeCall = output.getAll();

        assertThat(service.draftOnResolve(ISSUE, outcome)).isEmpty();
        assertThat(client.calls).isZero();
        assertThat(output.getAll()).isEqualTo(outputBeforeCall);
    }

    @Test
    void AC_006_3_missingOutcomeIsRejectedBeforeDrafting() {
        StubLlmClient client = new StubLlmClient(() -> VALID_ANSWER);
        SolutionAiService service = service(client);

        assertThatThrownBy(() -> service.draftOnResolve(ISSUE, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("outcome");
        assertThat(client.calls).isZero();
    }

    private SolutionAiService service(LlmClient client) {
        return new SolutionAiServiceImpl(
                client,
                new ObjectMapper(),
                new StaticListableBeanFactory().getBeanProvider(SimilarSolutions.class),
                sections -> null,
                "0.9");
    }

    private static final class StubLlmClient implements LlmClient {
        private final Supplier<String> answer;
        private int calls;

        private StubLlmClient(Supplier<String> answer) {
            this.answer = answer;
        }

        @Override
        public String chat(List<ChatMessage> messages, Map<String, Object> jsonSchema) {
            calls++;
            return answer.get();
        }
    }
}
