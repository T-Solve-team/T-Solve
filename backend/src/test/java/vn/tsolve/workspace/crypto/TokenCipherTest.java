package vn.tsolve.workspace.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import java.util.stream.Stream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.workspace.entity.WorkspaceInfo;

@ExtendWith(OutputCaptureExtension.class)
class TokenCipherTest {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String TOKEN = "obviously-fake-jira-token-秘密";
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-0000-0000-000000000119");
    private static final TokenCipher CIPHER = cipher(KEY);

    @Test
    @DisplayName("AC-011.5 encrypts with AES-256-GCM and a 96-bit nonce in the v1 envelope")
    void encryptsWithTheSpecifiedEnvelope() throws Exception {
        String encrypted = CIPHER.encrypt(WORKSPACE, TOKEN);

        assertThat(encrypted).startsWith("v1:").doesNotContain(TOKEN);
        byte[] packed = Base64.getDecoder().decode(encrypted.substring(3));
        assertThat(packed).hasSize(12 + TOKEN.getBytes(StandardCharsets.UTF_8).length + 16);
        Cipher independent = Cipher.getInstance("AES/GCM/NoPadding");
        independent.init(
                Cipher.DECRYPT_MODE,
                new SecretKeySpec(Base64.getDecoder().decode(KEY), "AES"),
                new GCMParameterSpec(128, Arrays.copyOfRange(packed, 0, 12)));
        independent.updateAAD(ByteBuffer.allocate(16)
                .putLong(WORKSPACE.getMostSignificantBits())
                .putLong(WORKSPACE.getLeastSignificantBits())
                .array());

        assertThat(new String(independent.doFinal(packed, 12, packed.length - 12), StandardCharsets.UTF_8))
                .isEqualTo(TOKEN);
        assertThat(CIPHER.decrypt(WORKSPACE, encrypted)).isEqualTo(TOKEN);
    }

    @Test
    @DisplayName("AC-011.5 generates a fresh nonce even for the same Workspace and token")
    void generatesFreshNonces() {
        String first = CIPHER.encrypt(WORKSPACE, TOKEN);
        String second = CIPHER.encrypt(WORKSPACE, TOKEN);

        byte[] firstNonce = Arrays.copyOf(Base64.getDecoder().decode(first.substring(3)), 12);
        byte[] secondNonce = Arrays.copyOf(Base64.getDecoder().decode(second.substring(3)), 12);
        assertThat(firstNonce).isNotEqualTo(secondNonce);
        assertThat(CIPHER.decrypt(WORKSPACE, first)).isEqualTo(TOKEN);
        assertThat(CIPHER.decrypt(WORKSPACE, second)).isEqualTo(TOKEN);
    }

    static Stream<ThrowingCallable> unauthenticatedDecrypts() {
        String encrypted = CIPHER.encrypt(WORKSPACE, TOKEN);
        byte[] otherKey = new byte[32];
        Arrays.fill(otherKey, (byte) 1);
        TokenCipher other = cipher(Base64.getEncoder().encodeToString(otherKey));
        return Stream.of(
                () -> CIPHER.decrypt(new UUID(119, 2), encrypted),
                () -> CIPHER.decrypt(WORKSPACE, flipByte(encrypted, 0)),
                () -> CIPHER.decrypt(WORKSPACE, flipByte(encrypted, 12)),
                () -> CIPHER.decrypt(WORKSPACE, flipByte(encrypted, -1)),
                () -> other.decrypt(WORKSPACE, encrypted));
    }

    private static String flipByte(String encrypted, int position) {
        byte[] packed = Base64.getDecoder().decode(encrypted.substring(3));
        packed[position < 0 ? packed.length - 1 : position] ^= 1;
        return "v1:" + Base64.getEncoder().encodeToString(packed);
    }

    @ParameterizedTest(name = "AC-011.5 rejects unauthenticated decrypt case {index}")
    @MethodSource("unauthenticatedDecrypts")
    @DisplayName("AC-011.5 authenticates the Workspace, nonce, ciphertext, tag and key")
    void rejectsUnauthenticatedCiphertext(ThrowingCallable decrypt) {
        assertThatThrownBy(decrypt)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Workspace token decryption failed")
                .hasNoCause();
    }

    @Test
    @DisplayName("AC-011.6 starts with a Base64 encoded 32-byte WORKSPACE_SECRET_KEY")
    void startsWithAValidKey() {
        runner(KEY).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(TokenCipher.class);
            TokenCipher configured = context.getBean(TokenCipher.class);
            assertThat(configured.decrypt(WORKSPACE, configured.encrypt(WORKSPACE, TOKEN)))
                    .isEqualTo(TOKEN);
        });
    }

    @Test
    @DisplayName("AC-011.6 shared test configuration supplies the fake key for existing application contexts")
    void startsWithTheSharedTestConfiguration() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(TokenCipher.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(TokenCipher.class);
                    assertThat(context.getBean(TokenCipher.class).decrypt(WORKSPACE, CIPHER.encrypt(WORKSPACE, TOKEN)))
                            .isEqualTo(TOKEN);
                });
    }

    @Test
    @DisplayName("AC-011.6 refuses startup with a missing WORKSPACE_SECRET_KEY")
    void refusesAMissingKey() {
        runner(null).run(context -> {
            assertThat(context).hasFailed();
            assertThat(stackTrace(context.getStartupFailure())).contains("WORKSPACE_SECRET_KEY");
        });
    }

    @ParameterizedTest(name = "AC-011.6 rejects invalid key case {index}")
    @MethodSource("invalidKeys")
    @DisplayName("AC-011.6 refuses blank malformed or wrong-length keys without exposing the value")
    void refusesInvalidKeys(String invalid, CapturedOutput output) {
        runner(invalid).run(context -> {
            assertThat(context).hasFailed();
            String failure = stackTrace(context.getStartupFailure());
            assertThat(failure).contains("WORKSPACE_SECRET_KEY");
            if (!invalid.isBlank()) {
                assertThat(failure).doesNotContain(invalid);
                assertThat(output.getAll()).doesNotContain(invalid);
            }
        });
    }

    static Stream<String> invalidKeys() {
        return Stream.concat(
                Stream.of("", " ", "obviously-fake-invalid-key!", "${UNSET_FAKE_KEY}"),
                Stream.of(16, 24, 31, 33).map(length -> Base64.getEncoder().encodeToString(new byte[length])));
    }

    @ParameterizedTest(name = "AC-011.7 sanitizes malformed ciphertext case {index}")
    @MethodSource("invalidCiphertexts")
    @DisplayName("AC-011.7 decryption diagnostics never expose ciphertext or decoder causes")
    void sanitizesDecryptionFailures(String invalid, CapturedOutput output) {
        assertThatThrownBy(() -> CIPHER.decrypt(WORKSPACE, invalid))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Workspace token decryption failed")
                .hasNoCause();
        assertThat(output.getAll()).doesNotContain(TOKEN);
        if (invalid != null && !invalid.isBlank()) {
            assertThat(output.getAll()).doesNotContain(invalid);
        }
    }

    static Stream<String> invalidCiphertexts() {
        return Stream.of(
                null,
                "",
                TOKEN,
                "v2:" + TOKEN,
                "v1:" + TOKEN,
                "v1:AA==",
                "v1:" + Base64.getEncoder().encodeToString(new byte[28]));
    }

    static Stream<Arguments> invalidEncryptionInputs() {
        return Stream.of(Arguments.of(null, TOKEN), Arguments.of(WORKSPACE, null));
    }

    @ParameterizedTest
    @MethodSource("invalidEncryptionInputs")
    @DisplayName("AC-011.7 encryption failures never expose the input token")
    void sanitizesEncryptionFailures(UUID workspaceId, String token, CapturedOutput output) {
        assertThatThrownBy(() -> CIPHER.encrypt(workspaceId, token))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Workspace token encryption failed")
                .hasNoCause();
        assertThat(output.getAll()).doesNotContain(TOKEN);
    }

    @Test
    @DisplayName("AC-014.6 cipher diagnostics and the Workspace entity hold no token (KAN-349)")
    void hidesSecretsInDiagnosticsAndJson() throws Exception {
        String encrypted = CIPHER.encrypt(WORKSPACE, TOKEN);
        WorkspaceInfo workspace = new WorkspaceInfo(
                WORKSPACE, "Fake company", "https://fake.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421");

        assertThat(workspace.toString()).doesNotContain(TOKEN, encrypted, KEY);
        assertThat(CIPHER.toString()).doesNotContain(TOKEN, encrypted, KEY);
        assertThat(new ObjectMapper().writeValueAsString(workspace))
                .doesNotContain(TOKEN, encrypted, "serviceAccountApiToken", "serviceAccountEmail");
    }

    private static TokenCipher cipher(String key) {
        return new TokenCipher(new MockEnvironment().withProperty("tsolve.workspace.secret-key", key));
    }

    private static ApplicationContextRunner runner(String key) {
        return new ApplicationContextRunner()
                .withInitializer(context -> {
                    var sources = context.getEnvironment().getPropertySources();
                    sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                    sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                    try {
                        for (var source : new YamlPropertySourceLoader()
                                .load("application.yml", new ClassPathResource("application.yml"))) {
                            sources.addLast(source);
                        }
                    } catch (IOException exception) {
                        throw new UncheckedIOException(exception);
                    }
                    if (key != null) {
                        context.getEnvironment()
                                .getPropertySources()
                                .addFirst(new org.springframework.core.env.MapPropertySource(
                                        "fakeWorkspaceKey", java.util.Map.of("WORKSPACE_SECRET_KEY", key)));
                    }
                })
                .withUserConfiguration(TokenCipher.class);
    }

    private static String stackTrace(Throwable failure) {
        StringWriter text = new StringWriter();
        failure.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
