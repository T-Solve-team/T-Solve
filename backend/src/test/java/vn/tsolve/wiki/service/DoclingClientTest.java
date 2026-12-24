package vn.tsolve.wiki.service;

import static com.github.tomakehurst.wiremock.client.WireMock.aMultipart;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.binaryEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

class DoclingClientTest {
    private static final String PATH = "/v1/convert/file";
    private final WireMockServer server = new WireMockServer(options().dynamicPort());

    @BeforeEach
    void start() {
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @ParameterizedTest
    @CsvSource({
        "application/pdf, document.pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document, document.docx"
    })
    void postsTheStoredBytesAndRequestsMarkdown_AC_007_4(String contentType, String expectedFileName) {
        byte[] bytes = {0, 1, 2, 3};
        server.stubFor(post(PATH)
                .withMultipartRequestBody(aMultipart("files")
                        .withHeader("Content-Disposition", containing("filename=\"" + expectedFileName + "\""))
                        .withHeader("Content-Type", equalTo(contentType))
                        .withBody(binaryEqualTo(bytes)))
                .withMultipartRequestBody(aMultipart("to_formats").withBody(equalTo("md")))
                .withMultipartRequestBody(aMultipart("do_ocr").withBody(equalTo("false")))
                .willReturn(okJson("{\"document\":{\"md_content\":\"# Heading\\nText\"}}")));

        assertThat(new DoclingClient(server.baseUrl(), "2s")
                        .convert(() -> new ByteArrayInputStream(bytes), contentType))
                .isEqualTo("# Heading\nText");
    }

    @ParameterizedTest
    @MethodSource("unusableConversions")
    void rejectsUnusableConversions_AC_007_8(
            boolean configured,
            String timeout,
            ResponseDefinitionBuilder response,
            Supplier<InputStream> stream,
            Class<? extends Throwable> expected,
            String expectedMessagePart) {
        if (response != null) server.stubFor(post(PATH).willReturn(response));
        var client = new DoclingClient(configured ? server.baseUrl() : "", timeout);
        assertThatThrownBy(() -> client.convert(stream, "application/pdf"))
                .isInstanceOf(expected)
                .hasMessageContaining(expectedMessagePart);
    }

    private static Stream<Arguments> unusableConversions() {
        Supplier<InputStream> okStream = () -> new ByteArrayInputStream(new byte[] {1});
        Supplier<InputStream> failingClose = () -> new ByteArrayInputStream(new byte[] {1}) {
            @Override
            public void close() throws IOException {
                throw new IOException("close failed");
            }
        };
        return Stream.of(
                Arguments.of(false, "120s", null, okStream, IllegalStateException.class, "unconfigured"),
                Arguments.of(
                        true, "120s", aResponse().withStatus(503), okStream, RestClientResponseException.class, "503"),
                Arguments.of(
                        true, "500ms", okJson("{}").withFixedDelay(1500), okStream, ResourceAccessException.class, ""),
                Arguments.of(
                        true, "120s", aResponse().withStatus(200), okStream, IllegalStateException.class, "failed"),
                Arguments.of(
                        true,
                        "120s",
                        okJson("{\"status\":\"failure\",\"document\":{\"md_content\":\"Partial\"}}"),
                        okStream,
                        IllegalStateException.class,
                        "failed"),
                Arguments.of(
                        true,
                        "120s",
                        okJson("{\"document\":{\"md_content\":\"\\n \\t\"}}"),
                        okStream,
                        IllegalStateException.class,
                        "no Markdown"),
                Arguments.of(
                        true,
                        "120s",
                        okJson("{\"document\":{}}"),
                        okStream,
                        IllegalStateException.class,
                        "no Markdown"),
                Arguments.of(
                        true,
                        "120s",
                        okJson("{\"document\":{\"md_content\":\"# Ok\"}}"),
                        failingClose,
                        UncheckedIOException.class,
                        "close failed"));
    }
}
