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
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.PGConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.common.config.WebConfig;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.service.SessionStatusService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.impl.NotificationStreamServiceImpl;
import vn.tsolve.review.service.impl.ReviewQueueEventServiceImpl;
import vn.tsolve.wiki.controller.WikiDocumentController;
import vn.tsolve.wiki.dto.WikiDocumentFile;
import vn.tsolve.wiki.exception.WikiStorageUnavailableException;
import vn.tsolve.wiki.service.WikiBrowseService;
import vn.tsolve.wiki.service.WikiSearchService;
import vn.tsolve.wiki.service.WikiUploadService;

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

    /** Signs the request in; its value names the test that sent it. */
    private static final String SIGNED_IN = "X-Test-Signed-In";

    private static volatile String testId = "";
    private static final Duration HEARTBEAT = Duration.ofMillis(100);
    private static final int CLOSES = 12;
    /** Every dispatch after the first one of a request, recorded when it has returned. */
    private static final List<DispatcherType> DISPATCHES = new CopyOnWriteArrayList<>();
    /** One permit for each opening request that has returned. */
    private static final Semaphore OPENED = new Semaphore(0);
    /** A request with this header waits for RELEASED between the servlet and the security chain's header writer. */
    private static final String HOLD = "X-Test-Hold";

    private static final Semaphore RELEASED = new Semaphore(0);
    /** The size of the send pool of each stream service. */
    private static final int SEND_THREADS = 4;

    private static final Semaphore SERVLET_RETURNED = new Semaphore(0);
    /** The threads that read or changed the response headers of a held request. */
    private static final List<String> HEADER_THREADS = new CopyOnWriteArrayList<>();

    private static final String DOWNLOAD = "/api/v1/wiki/documents/";
    private static final UUID FILE = UUID.randomUUID();
    private static final UUID UNKNOWN = UUID.randomUUID();
    private static final UUID UNREADABLE = UUID.randomUUID();
    private static final UUID NO_STORAGE = UUID.randomUUID();
    private static final byte[] HALF = "0123456789".repeat(5_000).getBytes(StandardCharsets.US_ASCII);
    /** The second half of the file waits for a permit. */
    private static final Semaphore MORE = new Semaphore(0);

    @LocalServerPort
    private int port;

    @Autowired
    private NotificationStreamServiceImpl notifications;

    @Autowired
    private ReviewQueueEventServiceImpl reviewQueue;

    @BeforeEach
    void reset() {
        testId = UUID.randomUUID().toString();
        DISPATCHES.clear();
        OPENED.drainPermits();
        RELEASED.drainPermits();
        SERVLET_RETURNED.drainPermits();
        MORE.drainPermits();
        HEADER_THREADS.clear();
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

    /**
     * Tomcat's response headers are not thread-safe. The send threads wait until the servlet has returned; then the
     * request thread waits, just before the security chain adds its headers, until the client has the first bytes.
     * Whoever sends those bytes writes the headers.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/v1/notifications/stream", "/api/v1/review-queue/events"})
    void onlyTheRequestThreadWritesTheHeadersOfAStream_BUG_585(String path) throws Exception {
        var service = path.contains("notifications") ? notifications : reviewQueue;
        var sends = (ExecutorService) ReflectionTestUtils.getField(service, "sends");
        for (int i = 0; i < SEND_THREADS; i++) {
            sends.submit(() -> SERVLET_RETURNED.tryAcquire(10, TimeUnit.SECONDS));
        }

        try (Socket socket = open(path, HOLD + ": 1\r\n")) {
            RELEASED.release();
            assertThat(OPENED.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(HEADER_THREADS).isNotEmpty().allMatch(thread -> thread.contains("-exec-"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/v1/notifications/stream", "/api/v1/review-queue/events", "/api/v1/ordinary"})
    void sendsEachSecurityHeaderOnce_BUG_585(String path) throws Exception {
        List<String> head;
        try (Socket socket = open(path)) {
            var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            head = reader.lines().takeWhile(line -> !line.isEmpty()).toList();
        }

        for (String header : List.of(
                "X-Content-Type-Options: nosniff",
                "X-XSS-Protection: 0",
                "Cache-Control: no-cache, no-store, max-age=0, must-revalidate",
                "Pragma: no-cache",
                "Expires: 0",
                "X-Frame-Options: DENY")) {
            String name = header.substring(0, header.indexOf(':') + 1);
            assertThat(head).filteredOn(line -> line.startsWith(name)).containsExactly(header);
        }
    }

    /** As for a stream: the file waits, unless the request thread itself writes it, until the servlet has returned. */
    @Test
    void onlyTheRequestThreadWritesTheHeadersOfADownload_BUG_585() throws Exception {
        MORE.release();
        try (Socket socket = open(DOWNLOAD + FILE + "/file", HOLD + ": 1\r\n")) {
            RELEASED.release();
            assertThat(OPENED.tryAcquire(10, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(HEADER_THREADS).isNotEmpty().allMatch(thread -> thread.contains("-exec-"));
    }

    @Test
    void streamsADownloadWithItsHeadersOnce_BUG_585() throws Exception {
        try (Socket socket = open(DOWNLOAD + FILE + "/file", "Connection: close\r\n")) {
            // the first bytes have arrived while the second half is not written yet: the file is streamed
            MORE.release();
            String rest = new String(socket.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
            int end = rest.indexOf("\r\n\r\n");

            assertThat(rest.substring(end + 4)).isEqualTo(new String(HALF, StandardCharsets.US_ASCII).repeat(2));
            assertThat(rest.substring(0, end).lines())
                    .filteredOn(line -> line.startsWith("Content-") || line.matches("(X-|Cache|Pragma|Expires).*"))
                    .containsExactlyInAnyOrder(
                            "Content-Type: application/pdf",
                            "Content-Length: " + 2 * HALF.length,
                            "Content-Disposition: attachment; filename=\"=?UTF-8?Q?guide.pdf?=\";"
                                    + " filename*=UTF-8''guide.pdf",
                            "X-Content-Type-Options: nosniff",
                            "X-XSS-Protection: 0",
                            "Cache-Control: no-cache, no-store, max-age=0, must-revalidate",
                            "Pragma: no-cache",
                            "Expires: 0",
                            "X-Frame-Options: DENY");
        }
    }

    @Test
    void answersAFailedDownloadWithAProblem_BUG_585() throws Exception {
        assertThat(failedDownload(UNKNOWN)).startsWith("HTTP/1.1 404").contains("\"code\":\"MSG110\"");
        // the storage fails before the first byte
        assertThat(failedDownload(UNREADABLE)).startsWith("HTTP/1.1 500").contains("\"code\":\"MSG06\"");
        assertThat(failedDownload(NO_STORAGE)).startsWith("HTTP/1.1 503").contains("\"code\":\"MSG06\"");
    }

    private String failedDownload(UUID id) throws IOException {
        try (Socket socket = send(DOWNLOAD + id + "/file", "Connection: close\r\n")) {
            String answer = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(answer).contains("Content-Type: application/problem+json");
            return answer;
        }
    }

    private Socket open(String path) throws IOException {
        return open(path, "");
    }

    private Socket open(String path, String extraHeader) throws IOException {
        Socket socket = send(path, extraHeader);
        byte[] head = new byte[12];
        socket.getInputStream().readNBytes(head, 0, head.length);
        assertThat(new String(head, StandardCharsets.US_ASCII)).isEqualTo("HTTP/1.1 200");
        return socket;
    }

    private Socket send(String path, String extraHeader) throws IOException {
        Socket socket = new Socket("localhost", port);
        socket.setSoTimeout(10_000);
        socket.getOutputStream()
                .write(("GET " + path + " HTTP/1.1\r\nHost: localhost\r\nAccept: text/event-stream, */*\r\n" + SIGNED_IN
                                + ": " + testId + "\r\n" + extraHeader + "\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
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
        TaskExecutionAutoConfiguration.class, // the application's pool, which Boot also gives to Spring MVC
        SecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class
    })
    @Import({SecurityConfig.class, WebConfig.class, GlobalExceptionHandler.class, Streams.class})
    static class StreamServer {

        @Bean
        FilterRegistrationBean<Filter> dispatchRecorder() {
            Filter filter = (request, response, chain) -> {
                DispatcherType type = request.getDispatcherType();
                String sender = ((HttpServletRequest) request).getHeader(SIGNED_IN);
                boolean held = ((HttpServletRequest) request).getHeader(HOLD) != null;
                try {
                    chain.doFilter(request, held ? new RecordingResponse((HttpServletResponse) response) : response);
                } finally {
                    boolean ours = testId.equals(sender); // not a stream that an earlier test left
                    if (ours && type == DispatcherType.REQUEST) {
                        OPENED.release();
                    } else if (ours) {
                        DISPATCHES.add(type);
                    }
                }
            };
            var registration = new FilterRegistrationBean<>(filter);
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            registration.setDispatcherTypes(EnumSet.allOf(DispatcherType.class));
            return registration;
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

        @Bean
        WikiDocumentController wikiDocuments() {
            var uploads = mock(WikiUploadService.class);
            when(uploads.download(any(), any())).thenAnswer(call -> {
                UUID id = call.getArgument(1);
                if (id.equals(UNKNOWN)) {
                    throw new NotFoundException("MSG110", Map.of());
                }
                Thread requestThread = Thread.currentThread();
                boolean held =
                        RequestContextHolder.currentRequestAttributes() instanceof ServletRequestAttributes attributes
                                && attributes.getRequest().getHeader(HOLD) != null;
                return new WikiDocumentFile("guide.pdf", "application/pdf", 2L * HALF.length, output -> {
                    if (id.equals(UNREADABLE)) {
                        throw new IOException("storage is down");
                    }
                    if (id.equals(NO_STORAGE)) {
                        throw new WikiStorageUnavailableException();
                    }
                    if (held && Thread.currentThread() != requestThread) {
                        await(SERVLET_RETURNED);
                    }
                    output.write(HALF);
                    await(MORE);
                    output.write(HALF);
                });
            });
            return new WikiDocumentController(mock(WikiBrowseService.class), mock(WikiSearchService.class), uploads);
        }

        private static void await(Semaphore semaphore) throws IOException {
            try {
                if (!semaphore.tryAcquire(10, TimeUnit.SECONDS)) {
                    throw new IOException("the test gave no permit");
                }
            } catch (InterruptedException interrupted) {
                throw new InterruptedIOException();
            }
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
            if (request.getHeader(HOLD) != null) {
                SERVLET_RETURNED.release(SEND_THREADS);
                try {
                    RELEASED.tryAcquire(10, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static final class RecordingResponse extends HttpServletResponseWrapper {
        RecordingResponse(HttpServletResponse response) {
            super(response);
        }

        @Override
        public boolean containsHeader(String name) {
            HEADER_THREADS.add(Thread.currentThread().getName());
            return super.containsHeader(name);
        }

        @Override
        public void setHeader(String name, String value) {
            HEADER_THREADS.add(Thread.currentThread().getName());
            super.setHeader(name, value);
        }

        @Override
        public void addHeader(String name, String value) {
            HEADER_THREADS.add(Thread.currentThread().getName());
            super.addHeader(name, value);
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

        @GetMapping("/api/v1/ordinary")
        String ordinary() {
            return "ok";
        }

        @GetMapping(value = "/api/v1/review-queue/events", produces = "text/event-stream")
        SseEmitter reviewQueue() {
            return reviewQueue.subscribe(UUID.randomUUID(), UUID.randomUUID(), Set.of(UUID.randomUUID()));
        }
    }
}
