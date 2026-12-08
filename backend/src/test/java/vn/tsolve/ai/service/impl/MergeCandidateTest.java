package vn.tsolve.ai.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.ai.dto.MergeSuggestion;
import vn.tsolve.ai.dto.SimilarSolution;
import vn.tsolve.ai.dto.SolutionContent;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.service.SimilarSolutions;
import vn.tsolve.ai.service.SolutionAiService;

class MergeCandidateTest {

    private static final UUID VIEWER_ID = UUID.randomUUID();
    private static final UUID SOLUTION_ID = UUID.randomUUID();
    private static final String TITLE = "Restore the service";
    private static final SolutionContent CONTENT = new SolutionContent(
            " Service outage ", "Service stopped", new SolutionSections("Unavailable", "", "Restart", null, "Staging"));

    private final SimilarSolutions similarSolutions = mock(SimilarSolutions.class);
    private final ObjectMapper mapper = mock(ObjectMapper.class);
    private final LlmClient llm = (messages, schema) -> {
        throw new AssertionError("Merge suggestions must not call the LLM");
    };
    private final Logger logger = (Logger) LoggerFactory.getLogger(SolutionAiServiceImpl.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void captureLogs() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(logs);
        logs.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.9", "0.8"})
    void AC_007_1_returnsClosestSolutionAtTheConfiguredThreshold(String threshold) {
        double similarity = Double.parseDouble(threshold);
        when(similarSolutions.closest(VIEWER_ID, CONTENT))
                .thenReturn(Optional.of(new SimilarSolution(SOLUTION_ID, TITLE, similarity)));

        assertThat(serviceWithSearch(threshold).mergeCandidate(VIEWER_ID, CONTENT))
                .contains(new MergeSuggestion(SOLUTION_ID, TITLE, similarity));
        verify(similarSolutions).closest(VIEWER_ID, CONTENT);
    }

    @Test
    void AC_007_2_returnsEmptyBelowThreshold() {
        when(similarSolutions.closest(VIEWER_ID, CONTENT))
                .thenReturn(Optional.of(new SimilarSolution(SOLUTION_ID, TITLE, 0.8999)));

        assertThat(serviceWithSearch("0.9").mergeCandidate(VIEWER_ID, CONTENT)).isEmpty();
        verify(similarSolutions).closest(VIEWER_ID, CONTENT);
    }

    @Test
    void AC_007_2_returnsEmptyWhenSearchFindsNoSolution() {
        when(similarSolutions.closest(VIEWER_ID, CONTENT)).thenReturn(Optional.empty());

        assertThat(serviceWithSearch("0.9").mergeCandidate(VIEWER_ID, CONTENT)).isEmpty();
        verify(similarSolutions).closest(VIEWER_ID, CONTENT);
    }

    @Test
    void AC_007_2_returnsEmptyWithoutLoggingWhenSearchBeanIsAbsent() {
        var beans = new StaticListableBeanFactory();
        var service = new SolutionAiServiceImpl(
                llm, mapper, beans.getBeanProvider(SimilarSolutions.class), sections -> null, "0.9");

        assertThat(service.mergeCandidate(VIEWER_ID, CONTENT)).isEmpty();
        assertThat(logs.list).isEmpty();
    }

    @Test
    void AC_007_3_returnsEmptyAndLogsOnlyTheFailureClass() {
        when(similarSolutions.closest(VIEWER_ID, CONTENT))
                .thenThrow(new IllegalArgumentException("Private issue text"));

        assertThat(serviceWithSearch("0.9").mergeCandidate(VIEWER_ID, CONTENT)).isEmpty();
        verify(similarSolutions).closest(VIEWER_ID, CONTENT);
        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .isEqualTo("op=merge outcome=failure error=IllegalArgumentException");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("blankContent")
    void AC_007_4_skipsSearchForBlankContent(SolutionContent content) {
        assertThat(serviceWithSearch("0.9").mergeCandidate(VIEWER_ID, content)).isEmpty();
        verifyNoInteractions(similarSolutions);
    }

    private static Stream<SolutionContent> blankContent() {
        return Stream.of(
                new SolutionContent("", " \t", null),
                new SolutionContent(null, "\n", new SolutionSections(" ", null, "\t", "", "\n")));
    }

    @Test
    void AC_007_6_returnsOnlyTheSuggestionAndLeavesContentUnchanged() {
        SolutionSections sections = new SolutionSections(" Unavailable ", null, "Restart", "", "Staging");
        SolutionContent content = new SolutionContent(" Service outage ", "Service stopped", sections);
        when(similarSolutions.closest(VIEWER_ID, content))
                .thenReturn(Optional.of(new SimilarSolution(SOLUTION_ID, TITLE, 0.95)));

        assertThat(serviceWithSearch("0.9").mergeCandidate(VIEWER_ID, content))
                .contains(new MergeSuggestion(SOLUTION_ID, TITLE, 0.95));
        assertThat(content.summary()).isEqualTo(" Service outage ");
        assertThat(content.description()).isEqualTo("Service stopped");
        assertThat(content.sections())
                .isSameAs(sections)
                .isEqualTo(new SolutionSections(" Unavailable ", null, "Restart", "", "Staging"));
        verify(similarSolutions).closest(VIEWER_ID, content);
        verifyNoMoreInteractions(similarSolutions);
        verifyNoInteractions(mapper);
        assertThat(logs.list).isEmpty();
    }

    private SolutionAiService serviceWithSearch(String threshold) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("similarSolutions", similarSolutions);
        return new SolutionAiServiceImpl(
                llm, mapper, beans.getBeanProvider(SimilarSolutions.class), sections -> null, threshold);
    }
}
