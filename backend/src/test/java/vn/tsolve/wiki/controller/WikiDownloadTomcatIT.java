package vn.tsolve.wiki.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.tsolve.common.config.WebConfig;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.SessionAuthenticationFilter;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.wiki.dto.WikiDocumentFile;
import vn.tsolve.wiki.exception.WikiStorageUnavailableException;
import vn.tsolve.wiki.service.WikiBrowseService;
import vn.tsolve.wiki.service.WikiSearchService;
import vn.tsolve.wiki.service.WikiUploadService;

/**
 * MockMvc exposes the PDF Content-Type to Spring's error handler, preventing it from writing the problem JSON.
 * Real Tomcat lets the handler write that response so we can check its length on the wire.
 */
@SpringBootTest(
        classes = WikiDownloadTomcatIT.DownloadServer.class,
        webEnvironment = RANDOM_PORT,
        properties = "tsolve.cors.allowed-origins=https://client.example.test")
@MockBean({WikiBrowseService.class, WikiSearchService.class})
class WikiDownloadTomcatIT {
    @LocalServerPort
    private int port;

    @MockBean
    private WikiUploadService uploads;

    @Test
    void aDownloadThatFailsBeforeTheFirstByteHasItsOwnLength_AC_002_12_BUG_586() throws Exception {
        var file = new WikiDocumentFile("guide.pdf", "application/pdf", 100_000, () -> {
            throw new WikiStorageUnavailableException();
        });

        var response = download(file);

        assertThat(response.statusCode()).isEqualTo(503);
        byte[] body = response.body();
        assertThat(new ObjectMapper().readTree(body).path("code").asText()).isEqualTo("MSG06");
        response.headers().firstValueAsLong("Content-Length").ifPresent(length -> {
            assertThat(length).isNotEqualTo(file.fileSize()).isEqualTo(body.length);
        });
        assertThat(response.headers().firstValue("Content-Disposition")).isEmpty();
    }

    @Test
    void aDownloadHasTheLengthOfItsFile_AC_002_12_BUG_586() throws Exception {
        byte[] bytes = "%PDF-original".getBytes(StandardCharsets.UTF_8);
        var file = new WikiDocumentFile("guide.pdf", "application/pdf", bytes.length, new ByteArrayResource(bytes));

        var response = download(file);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).containsExactly(bytes);
        assertThat(response.headers().firstValue("Content-Type")).contains("application/pdf");
        assertThat(response.headers().firstValueAsLong("Content-Length")).hasValue(bytes.length);
    }

    /** Tomcat's response headers are not thread-safe: the thread of the request must also write the file. */
    @Test
    void onlyTheRequestThreadWritesADownload_AC_002_12_BUG_588() throws Exception {
        byte[] bytes = "%PDF-original".getBytes(StandardCharsets.UTF_8);
        var writer = new AtomicReference<String>();
        var file = new WikiDocumentFile("guide.pdf", "application/pdf", bytes.length, () -> {
            writer.set(Thread.currentThread().getName());
            return new ByteArrayInputStream(bytes);
        });

        var response = download(file);

        assertThat(response.body()).containsExactly(bytes);
        assertThat(writer.get()).contains("-exec-").isEqualTo(SignIn.requestThread);
    }

    private HttpResponse<byte[]> download(WikiDocumentFile file) throws IOException, InterruptedException {
        UUID id = UUID.randomUUID();
        when(uploads.download(any(), eq(id))).thenReturn(file);
        URI uri = URI.create("http://localhost:" + port + "/api/v1/wiki/documents/" + id + "/file");
        var request =
                HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).build();
        try (var client =
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        }
    }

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
    @Import({SecurityConfig.class, WebConfig.class, GlobalExceptionHandler.class, WikiDocumentController.class})
    static class DownloadServer {
        @Bean
        SignIn signIn() {
            return new SignIn();
        }

        @Bean
        FilterRegistrationBean<SignIn> signInRegistration(SignIn filter) {
            var registration = new FilterRegistrationBean<>(filter);
            registration.setEnabled(false);
            return registration;
        }
    }

    static class SignIn extends OncePerRequestFilter implements SessionAuthenticationFilter {
        private static volatile String requestThread;

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            requestThread = Thread.currentThread().getName();
            var user = new TSolveUser(UUID.randomUUID(), "lan@example.test", "Lan", Set.of());
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
            SecurityContextHolder.setContext(context);
            new RequestAttributeSecurityContextRepository().saveContext(context, request, response);
            chain.doFilter(request, response);
        }
    }
}
