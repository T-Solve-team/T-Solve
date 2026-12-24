package vn.tsolve.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.PGConnection;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.error.ErrorMvcAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.common.config.WebConfig;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.service.SessionStatusService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.impl.NotificationStreamServiceImpl;
import vn.tsolve.review.service.impl.ReviewQueueEventServiceImpl;

/**
 * What a real Tomcat does when the browser leaves a live stream, which MockMvc cannot show: the production web
 * security chain and both stream services run, their database and session store are mocks.
 */
@SpringBootTest(
        classes = ClosedLiveStreamTomcatIT.StreamServer.class,
        webEnvironment = RANDOM_PORT,
        properties = "tsolve.cors.allowed-origins=https://client.example.test")
@ExtendWith(OutputCaptureExtension.class)
class ClosedLiveStreamTomcatIT {

    private static final String SIGNED_IN = "X-Test-Signed-In";
    private static final Duration HEARTBEAT = Duration.ofMillis(100);
    private static final int CLOSES = 12;
    /** Every dispatch after the first one of a request, recorded when it has returned. */
    private static final List<DispatcherType> DISPATCHES = new CopyOnWriteArrayList<>();
    /** One permit for each opening request that has returned. */
    private static final Semaphore OPENED = new Semaphore(0);

    @LocalServerPort
    private int port;

    @BeforeEach
    void reset() {
        DISPATCHES.clear();
        OPENED.drainPermits();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/v1/notifications/stream", "/api/v1/review-queue/events"})
    void closedStreamLogsNoError_BUG_583(String path, CapturedOutput output) throws Exception {
        for (int i = 0; i < CLOSES; i++) {
            Socket socket = open(path);
            if (i % 2 == 0) {
                socket.setSoLinger(true, 0); // a reset instead of a normal close
            }
            // a client that leaves before the opening request has returned gets no second dispatch at all
            assertThat(OPENED.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(20 + i * 20L); // leave at a different moment between two heartbeats
            socket.close();
        }
        // one dispatch ends each stream; its log lines are written before the recorder sees it return
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (DISPATCHES.size() < CLOSES && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }

        // an INCLUDE is Tomcat's own error page inside the stream's response, which the security chain refuses
        assertThat(DISPATCHES).hasSize(CLOSES).containsOnly(DispatcherType.ASYNC);
        assertThat(output.getAll())
                .doesNotContain(" ERROR ")
                .doesNotContain("AccessDeniedException")
                .doesNotContain("Failure in @ExceptionHandler")
                .doesNotContain("AsyncRequestNotUsableException");
    }

    private Socket open(String path) throws IOException {
        Socket socket = new Socket("localhost", port);
        socket.setSoTimeout(10_000);
        socket.getOutputStream()
                .write(("GET " + path + " HTTP/1.1\r\nHost: localhost\r\nAccept: text/event-stream\r\n" + SIGNED_IN
                                + ": 1\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
        byte[] head = new byte[12];
        socket.getInputStream().readNBytes(head, 0, head.length);
        assertThat(new String(head, StandardCharsets.US_ASCII)).isEqualTo("HTTP/1.1 200");
        return socket;
    }

    // Not @TestConfiguration: with only test components listed, Boot would also load the whole application.
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({
        PropertyPlaceholderAutoConfiguration.class,
        ServletWebServerFactoryAutoConfiguration.class,
        DispatcherServletAutoConfiguration.class,
        WebMvcAutoConfiguration.class,
        ErrorMvcAutoConfiguration.class,
        HttpMessageConvertersAutoConfiguration.class,
        JacksonAutoConfiguration.class,
        SecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class
    })
    @Import({SecurityConfig.class, WebConfig.class, GlobalExceptionHandler.class, Streams.class})
    static class StreamServer {

        @Bean
        FilterRegistrationBean<Filter> dispatchRecorder() {
            Filter filter = (request, response, chain) -> {
                DispatcherType type = request.getDispatcherType();
                try {
                    chain.doFilter(request, response);
                } finally {
                    if (type == DispatcherType.REQUEST) {
                        OPENED.release();
                    } else {
                        DISPATCHES.add(type);
                    }
                }
            };
            var registration = new FilterRegistrationBean<>(filter);
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            registration.setDispatcherTypes(EnumSet.allOf(DispatcherType.class));
            return registration;
        }

        /**
         * Keeps a separate race at the opening of a stream out of this test: the request thread adds the security
         * headers after the stream has started, while the send thread commits them, and Tomcat's headers are not
         * thread-safe.
         */
        @Bean
        static BeanPostProcessor securityHeadersBeforeTheStream() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessBeforeInitialization(Object bean, String name) {
                    if (bean instanceof HeaderWriterFilter filter) {
                        filter.setShouldWriteHeadersEagerly(true);
                    }
                    return bean;
                }
            };
        }

        /** Signs in as WebSessionFilter does, from a header instead of a session in Redis. */
        @Bean
        FilterRegistrationBean<HeaderSignIn> signInRegistration(HeaderSignIn filter) {
            var registration = new FilterRegistrationBean<>(filter);
            registration.setEnabled(false); // the security chain runs it
            return registration;
        }

        @Bean
        HeaderSignIn headerSignIn() {
            return new HeaderSignIn();
        }

        @Bean(destroyMethod = "shutdown")
        NotificationStreamServiceImpl notificationStreams() throws SQLException {
            var sessions = mock(SessionStatusService.class);
            when(sessions.isLive(any(), any(), any())).thenReturn(true);
            return new NotificationStreamServiceImpl(
                    listeningDatabase(),
                    new ThreadLocalTenantContext(id -> true),
                    mock(NotificationRepository.class),
                    sessions,
                    HEARTBEAT,
                    HEARTBEAT);
        }

        @Bean
        ReviewQueueEventServiceImpl reviewQueueStreams() throws SQLException {
            var tenant = mock(TenantScope.class);
            when(tenant.runIn(any(), any()))
                    .thenAnswer(call -> call.<Supplier<?>>getArgument(1).get());
            return new ReviewQueueEventServiceImpl(listeningDatabase(), tenant, Optional.empty(), HEARTBEAT);
        }

        private static DataSource listeningDatabase() throws SQLException {
            var driver = mock(PGConnection.class);
            when(driver.getNotifications(anyInt())).thenAnswer(call -> {
                Thread.sleep(50);
                return null;
            });
            var connection = mock(Connection.class);
            when(connection.createStatement()).thenReturn(mock(Statement.class));
            when(connection.prepareStatement(anyString())).thenReturn(mock(PreparedStatement.class));
            when(connection.unwrap(PGConnection.class)).thenReturn(driver);
            var dataSource = mock(DataSource.class);
            when(dataSource.getConnection()).thenReturn(connection);
            return dataSource;
        }
    }

    static class HeaderSignIn extends OncePerRequestFilter implements SessionAuthenticationFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            if (request.getHeader(SIGNED_IN) != null) {
                var user = new TSolveUser(UUID.randomUUID(), "lan@example.test", "Lan", Set.of());
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
                SecurityContextHolder.setContext(context);
                new RequestAttributeSecurityContextRepository().saveContext(context, request, response);
            }
            chain.doFilter(request, response);
        }
    }

    @RestController
    static class Streams {
        private final NotificationStreamServiceImpl notifications;
        private final ReviewQueueEventServiceImpl reviewQueue;

        Streams(NotificationStreamServiceImpl notifications, ReviewQueueEventServiceImpl reviewQueue) {
            this.notifications = notifications;
            this.reviewQueue = reviewQueue;
        }

        @GetMapping(value = "/api/v1/notifications/stream", produces = "text/event-stream")
        SseEmitter notifications() {
            return notifications.subscribe(UUID.randomUUID(), UUID.randomUUID(), "session");
        }

        @GetMapping(value = "/api/v1/review-queue/events", produces = "text/event-stream")
        SseEmitter reviewQueue() {
            return reviewQueue.subscribe(UUID.randomUUID(), UUID.randomUUID(), Set.of(UUID.randomUUID()));
        }
    }
}
