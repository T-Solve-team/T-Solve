package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import vn.tsolve.review.event.SuggestionMarkedWrongEvent;
import vn.tsolve.review.service.NeedsUpdateSignalService;
import vn.tsolve.search.feedback.event.TicketFeedbackChangedEvent;

class NeedsUpdateSignalListenerTest {

    @ParameterizedTest
    @MethodSource("ignoredEvents")
    void ignoresNullEventOrNullTicketId_AC_017_7(Consumer<NeedsUpdateSignalListener> dispatch) {
        NeedsUpdateSignalService delegate = mock(NeedsUpdateSignalService.class);
        dispatch.accept(new NeedsUpdateSignalListener(delegate));

        verifyNoInteractions(delegate);
    }

    private static Stream<Arguments> ignoredEvents() {
        return Stream.of(
                Arguments.of((Consumer<NeedsUpdateSignalListener>) listener -> listener.onRatingChanged(null)),
                Arguments.of((Consumer<NeedsUpdateSignalListener>)
                        listener -> listener.onRatingChanged(new TicketFeedbackChangedEvent(null))),
                Arguments.of((Consumer<NeedsUpdateSignalListener>) listener -> listener.onSuggestionMarkedWrong(null)),
                Arguments.of((Consumer<NeedsUpdateSignalListener>)
                        listener -> listener.onSuggestionMarkedWrong(new SuggestionMarkedWrongEvent(null))));
    }

    @ParameterizedTest
    @MethodSource("validEvents")
    void delegatesValidEventsToSignalService_AC_017_7(BiConsumer<NeedsUpdateSignalListener, UUID> dispatch) {
        NeedsUpdateSignalService delegate = mock(NeedsUpdateSignalService.class);
        UUID ticketId = UUID.randomUUID();

        dispatch.accept(new NeedsUpdateSignalListener(delegate), ticketId);

        verify(delegate).check(ticketId);
    }

    @ParameterizedTest
    @MethodSource("validEvents")
    void catchesCheckFailureAndLogsOnlyTicketUuid_AC_017_7(BiConsumer<NeedsUpdateSignalListener, UUID> dispatch) {
        NeedsUpdateSignalService delegate = mock(NeedsUpdateSignalService.class);
        UUID ticketId = UUID.randomUUID();
        doThrow(new IllegalStateException("secret-ticket-text")).when(delegate).check(eq(ticketId));

        NeedsUpdateSignalListener listener = new NeedsUpdateSignalListener(delegate);
        Logger logger = (Logger) LoggerFactory.getLogger(NeedsUpdateSignalListener.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            dispatch.accept(listener, ticketId);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }

        assertThat(appender.list).singleElement().satisfies(entry -> {
            assertThat(entry.getFormattedMessage())
                    .contains(ticketId.toString(), "IllegalStateException")
                    .doesNotContain("secret-ticket-text");
            assertThat(entry.getThrowableProxy()).isNull();
        });
    }

    private static Stream<Arguments> validEvents() {
        return Stream.of(
                Arguments.of((BiConsumer<NeedsUpdateSignalListener, UUID>)
                        (listener, id) -> listener.onRatingChanged(new TicketFeedbackChangedEvent(id))),
                Arguments.of((BiConsumer<NeedsUpdateSignalListener, UUID>)
                        (listener, id) -> listener.onSuggestionMarkedWrong(new SuggestionMarkedWrongEvent(id))));
    }
}
