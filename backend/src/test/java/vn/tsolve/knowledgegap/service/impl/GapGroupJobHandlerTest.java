package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import vn.tsolve.knowledgegap.exception.KnowledgeGapGroupingException;
import vn.tsolve.knowledgegap.service.GapGroupingService;

class GapGroupJobHandlerTest {

    private static final String SECRET_QUESTION = "How do I reset my payroll VPN token 987654?";

    private final GapGroupingService groupingService = mock(GapGroupingService.class);
    private GapGroupJobHandler handler;
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        handler = new GapGroupJobHandler(groupingService);
        logger = (Logger) LoggerFactory.getLogger(GapGroupJobHandler.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void registersKnowledgeGapGroupHandlerTypeAndDelegatesToGroupingService_AC_002_1() {
        UUID signalId = UUID.randomUUID();
        assertThat(handler.handlerType()).isEqualTo(GapJobQueue.GROUP_JOB_TYPE);

        handler.execute(signalId);

        verify(groupingService).group(signalId);
        assertThat(appender.list).isEmpty();
    }

    @Test
    void rethrowsSanitisedExceptionWithOnlySignalIdAndCauseClassAndNoCause_Edge6_Edge39_AC_002_6() {
        UUID signalId = UUID.randomUUID();
        doThrow(new DataAccessResourceFailureException(
                        "SQL failed for question '" + SECRET_QUESTION + "' vector=[0.12345]"))
                .when(groupingService)
                .group(signalId);

        assertThatThrownBy(() -> handler.execute(signalId))
                .isInstanceOf(KnowledgeGapGroupingException.class)
                .hasMessage("Knowledge gap grouping failed for signal " + signalId
                        + " (DataAccessResourceFailureException)")
                .hasNoCause()
                .satisfies(ex -> {
                    assertThat(ex.getCause()).isNull();
                    assertThat(ex.getMessage()).doesNotContain(SECRET_QUESTION).doesNotContain("0.12345");
                });

        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .isEqualTo("Knowledge gap grouping failed for signal " + signalId
                            + " (DataAccessResourceFailureException)")
                    .doesNotContain(SECRET_QUESTION)
                    .doesNotContain("0.12345");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void dropsNestedCauseChainContainingQuestionText_Edge39_AC_002_6() {
        UUID signalId = UUID.randomUUID();
        RuntimeException nested =
                new IllegalStateException("Outer failure", new IllegalArgumentException("Nested " + SECRET_QUESTION));
        doThrow(nested).when(groupingService).group(signalId);

        assertThatThrownBy(() -> handler.execute(signalId))
                .isInstanceOf(KnowledgeGapGroupingException.class)
                .hasMessage("Knowledge gap grouping failed for signal " + signalId + " (IllegalStateException)")
                .hasNoCause();
    }
}
