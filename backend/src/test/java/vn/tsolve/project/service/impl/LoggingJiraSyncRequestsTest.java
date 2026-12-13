package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import vn.tsolve.project.config.ProjectPortsConfig;
import vn.tsolve.project.service.JiraSyncRequests;

class LoggingJiraSyncRequestsTest {
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachAppender() {
        logger = (Logger) LoggerFactory.getLogger(LoggingJiraSyncRequests.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void logsStandInMessageWithoutThrowing_AC_014_4() {
        JiraSyncRequests requests = new ProjectPortsConfig().jiraSyncRequests();

        assertThat(requests).isInstanceOf(LoggingJiraSyncRequests.class);
        assertThatCode(requests::requestRun).doesNotThrowAnyException();
        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.getFirst().getLevel()).isEqualTo(Level.INFO);
        assertThat(appender.list.getFirst().getFormattedMessage())
                .isEqualTo("Synchronisation run requested; identity has no run trigger yet");
    }
}
