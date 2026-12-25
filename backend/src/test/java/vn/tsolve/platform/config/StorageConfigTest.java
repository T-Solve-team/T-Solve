package vn.tsolve.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.s3.S3Client;
import vn.tsolve.platform.service.FileStorage;

class StorageConfigTest {

    private final String accessKey = UUID.randomUUID().toString();
    private final String secretKey = UUID.randomUUID().toString();
    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(StorageConfig.class);

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    @DisplayName("AC-007.1 creates no storage when the endpoint is absent or blank")
    void createsNoStorageWithoutEndpoint_AC_007_1(String endpoint) {
        ApplicationContextRunner runner = endpoint == null
                ? contextRunner
                : contextRunner.withPropertyValues("tsolve.storage.endpoint=" + endpoint);
        runner.run(context -> assertThat(context)
                .hasNotFailed()
                .doesNotHaveBean(S3Client.class)
                .doesNotHaveBean(FileStorage.class));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validLimitSettings")
    @DisplayName("AC-007.1 binds storage settings with explicit or defaulted TTL and size limits without secrets in "
            + "toString")
    void bindsStoragePropertiesWithExplicitOrDefaultLimits_AC_007_1(
            String label, String ttlValue, String maxBytesValue, long expectedTtl, long expectedMaxBytes) {
        configuredRunner()
                .withPropertyValues(
                        "tsolve.storage.url-ttl-seconds=" + ttlValue, "tsolve.storage.max-bytes=" + maxBytesValue)
                .run(context -> {
                    assertThat(context)
                            .hasNotFailed()
                            .hasSingleBean(FileStorage.class)
                            .hasSingleBean(S3Client.class)
                            .hasSingleBean(StorageConfig.StorageProperties.class);
                    StorageConfig.StorageProperties properties = context.getBean(StorageConfig.StorageProperties.class);
                    assertThat(properties.endpoint()).isEqualTo("http://127.0.0.1:3900");
                    assertThat(properties.accessKey()).isEqualTo(accessKey);
                    assertThat(properties.secretKey()).isEqualTo(secretKey);
                    assertThat(properties.bucket()).isEqualTo("storage-test");
                    assertThat(properties.publicUrlPattern()).isEqualTo("http://{site}.localhost");
                    assertThat(properties.urlTtlSeconds()).isEqualTo(expectedTtl);
                    assertThat(properties.maxBytes()).isEqualTo(expectedMaxBytes);
                    assertThat(properties.toString())
                            .isEqualTo("StorageProperties[urlTtlSeconds=" + expectedTtl + ", maxBytes="
                                    + expectedMaxBytes + "]")
                            .doesNotContain(accessKey, secretKey);
                });
    }

    static Stream<Arguments> validLimitSettings() {
        return Stream.of(
                arguments("explicit limits", "60", "1024", 60L, 1024L),
                arguments("empty limits fall back to defaults", "", "", 300L, 10485760L));
    }

    @ParameterizedTest
    @CsvSource({
        "url-ttl-seconds=604801, FILE_STORAGE_URL_TTL_SECONDS",
        "max-bytes=104857601, FILE_STORAGE_MAX_BYTES",
        "max-bytes=0, FILE_STORAGE_MAX_BYTES",
        "url-ttl-seconds=0, FILE_STORAGE_URL_TTL_SECONDS",
        "secret-key=, FILE_STORAGE_SECRET_KEY",
        "public-url-pattern=http://localhost, FILE_STORAGE_PUBLIC_URL_PATTERN"
    })
    @DisplayName("AC-007.12 refuses invalid settings at startup without disclosing the secret")
    void refusesInvalidStorageSettingsAtStartup_AC_007_12(String setting, String variable) {
        configuredRunner().withPropertyValues("tsolve.storage." + setting).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasMessageNotContaining(secretKey)
                    .rootCause()
                    .hasMessageContaining(variable)
                    .hasMessageNotContaining(secretKey);
        });
    }

    private ApplicationContextRunner configuredRunner() {
        return contextRunner.withPropertyValues(
                "tsolve.storage.endpoint=http://127.0.0.1:3900",
                "tsolve.storage.access-key=" + accessKey,
                "tsolve.storage.secret-key=" + secretKey,
                "tsolve.storage.bucket=storage-test",
                "tsolve.storage.public-url-pattern=http://{site}.localhost",
                "tsolve.storage.url-ttl-seconds=60",
                "tsolve.storage.max-bytes=1024");
    }
}
