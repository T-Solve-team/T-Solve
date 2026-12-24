package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.postgresql.util.PSQLException;
import org.postgresql.util.PSQLState;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.console.dto.SignupReceived;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.dto.SiteNameAnswer;
import vn.tsolve.console.entity.SignupEmailCode;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.SignupEmailCodeRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

class SignupServiceImplTest {
    private static final Instant NOW = Instant.parse("2026-12-18T20:00:01.123456789Z");
    private static final Instant STORED = NOW.truncatedTo(ChronoUnit.MICROS);
    private static final String TOKEN = "verify-token";
    private static final String TOKEN_HASH = SignupTokens.hash(TOKEN);
    private static final UUID ATTEMPT_ID = UUID.randomUUID();

    private final SignupEmailCodeRepository codes = mock(SignupEmailCodeRepository.class);
    private final WorkspaceSignupRepository signups = mock(WorkspaceSignupRepository.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final SignupRateLimiter limits = mock(SignupRateLimiter.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);
    private final SignupServiceImpl service = new SignupServiceImpl(
            codes,
            signups,
            catalog,
            limits,
            new TransactionTemplate(mock(PlatformTransactionManager.class)),
            outbox,
            Clock.fixed(NOW, ZoneOffset.UTC),
            "https://{slug}.example.test");

    private static SignupEmailCode verifiedCode() {
        return new SignupEmailCode(
                ATTEMPT_ID,
                "Alice@Acme.Test",
                "codeHash",
                "linkHash",
                TOKEN_HASH,
                0,
                STORED.minusSeconds(30),
                STORED.plusSeconds(300),
                "VERIFIED",
                STORED.plusSeconds(1800),
                true);
    }

    private static WorkspaceSummary workspace(String siteName, String domain) {
        return new WorkspaceSummary(
                UUID.randomUUID(),
                siteName,
                "Company",
                WorkspaceStatus.ACTIVE,
                domain,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    @Test
    void submitsValidSignupTrimmingSpacesAndQueuesReceipt_AC_002_7_AC_002_13() {
        when(codes.lockVerified(TOKEN_HASH, STORED)).thenReturn(Optional.of(verifiedCode()));
        when(catalog.findAll()).thenReturn(List.of(workspace("other", "other.test")));

        var result = service.submit(TOKEN, new SignupSubmit("  Acme Corp  ", "acme"));

        assertThat(result).isEqualTo(new SignupReceived("alice@acme.test"));
        verify(signups).lockEmail("alice@acme.test");
        verify(signups).replacePending("alice@acme.test");
        verify(signups).insertPending("Acme Corp", "acme", "acme.test", "alice@acme.test", true, STORED);
        verify(codes).consume(ATTEMPT_ID, STORED);
        var mail = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queuePlatform(mail.capture());
        assertThat(mail.getValue().recipient()).isEqualTo("alice@acme.test");
        assertThat(mail.getValue().bodyText()).contains("acme");
    }

    @ParameterizedTest
    @CsvSource(
            value = {"NULL, 0", "dead-token, 1"},
            nullValues = "NULL")
    void rejectsMissingOrDeadTokenOnSubmit_AC_002_1(String token, int lockCalls) {
        assertThatThrownBy(() -> service.submit(token, new SignupSubmit("Acme", "acme")))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(p.getBody().getProperties().get("params")).isEqualTo(Map.of("reason", "VERIFY_AGAIN"));
                });
        verify(codes, times(lockCalls)).lockVerified(anyString(), any());
        verifyNoInteractions(signups, catalog, limits, outbox);
    }

    static Stream<Arguments> invalidSubmissions() {
        return Stream.of(
                Arguments.of(null, "acme", "companyName", "MSG01", Map.of()),
                Arguments.of("   ", "acme", "companyName", "MSG01", Map.of()),
                Arguments.of(
                        "a".repeat(201),
                        "acme",
                        "companyName",
                        ProblemDetails.UNEXPECTED_ERROR,
                        Map.of("reason", "COMPANY_NAME_TOO_LONG")),
                Arguments.of("Acme", null, "siteName", "MSG126", Map.of()),
                Arguments.of("Acme", "Bad_Site", "siteName", "MSG126", Map.of()),
                Arguments.of("Acme", "admin", "siteName", "MSG139", Map.of()));
    }

    @ParameterizedTest
    @MethodSource("invalidSubmissions")
    void rejectsInvalidCompanyOrSiteName_AC_002_2_AC_002_4(
            String company, String site, String field, String code, Map<String, Object> params) {
        when(codes.lockVerified(TOKEN_HASH, STORED)).thenReturn(Optional.of(verifiedCode()));

        assertThatThrownBy(() -> service.submit(TOKEN, new SignupSubmit(company, site)))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(p.getBody().getProperties().get("fieldErrors"))
                            .isEqualTo(List.of(new ProblemDetails.FieldError(field, code, params)));
                });
        verifyNoInteractions(signups, catalog, outbox);
    }

    @ParameterizedTest
    @CsvSource({"true, false, 0", "false, true, 1"})
    void rejectsSubmitWhenProvisioning_AC_002_12(boolean beforeReplace, boolean afterReplace, int replaceCalls) {
        when(codes.lockVerified(TOKEN_HASH, STORED)).thenReturn(Optional.of(verifiedCode()));
        when(signups.hasProvisioning("alice@acme.test")).thenReturn(beforeReplace, afterReplace);

        assertThatThrownBy(() -> service.submit(TOKEN, new SignupSubmit("Acme", "acme")))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(p.getBody().getProperties().get("params")).isEqualTo(Map.of("reason", "PROVISIONING"));
                });
        verify(signups, times(replaceCalls)).replacePending("alice@acme.test");
        verify(signups, never()).insertPending(anyString(), anyString(), anyString(), anyString(), anyBoolean(), any());
        verifyNoInteractions(outbox);
    }

    @ParameterizedTest
    @CsvSource({
        "true, false, false, false, siteName, MSG125",
        "false, true, false, false, siteName, MSG125",
        "false, false, true, false, email, MSG138",
        "false, false, false, true, email, MSG138"
    })
    void rejectsTakenSiteOrDomain_AC_002_5_AC_002_6(
            boolean catalogSite,
            boolean signupSite,
            boolean signupDomain,
            boolean catalogDomain,
            String field,
            String code) {
        when(codes.lockVerified(TOKEN_HASH, STORED)).thenReturn(Optional.of(verifiedCode()));
        when(catalog.findBySiteName("acme"))
                .thenReturn(catalogSite ? Optional.of(workspace("acme", "other.test")) : Optional.empty());
        when(signups.holdsSiteName("acme")).thenReturn(signupSite);
        when(signups.holdsDomain("acme.test")).thenReturn(signupDomain);
        when(catalog.findAll()).thenReturn(catalogDomain ? List.of(workspace("other", "ACME.TEST")) : List.of());

        assertThatThrownBy(() -> service.submit(TOKEN, new SignupSubmit("Acme", "acme")))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(p.getBody().getProperties().get("fieldErrors"))
                            .isEqualTo(List.of(new ProblemDetails.FieldError(field, code, Map.of())));
                });
        verify(signups, never()).insertPending(anyString(), anyString(), anyString(), anyString(), anyBoolean(), any());
        verifyNoInteractions(outbox);
    }

    @ParameterizedTest
    @CsvSource({"ux_workspace_signup_open_site, siteName, MSG125", "ux_workspace_signup_open_domain, email, MSG138"})
    void mapsDuplicateKeyConstraintRaces_AC_002_11(String constraint, String field, String code) {
        when(codes.lockVerified(TOKEN_HASH, STORED)).thenReturn(Optional.of(verifiedCode()));
        var serverError = mock(ServerErrorMessage.class);
        when(serverError.getConstraint()).thenReturn(constraint);
        var race = new DuplicateKeyException("dup", new PSQLException(serverError));
        doThrow(race).when(signups).insertPending("Acme", "acme", "acme.test", "alice@acme.test", true, STORED);

        assertThatThrownBy(() -> service.submit(TOKEN, new SignupSubmit("Acme", "acme")))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(p.getBody().getProperties().get("fieldErrors"))
                            .isEqualTo(List.of(new ProblemDetails.FieldError(field, code, Map.of())));
                });
        verify(codes, never()).consume(any(), any());
        verifyNoInteractions(outbox);
    }

    static Stream<Arguments> unmappedDuplicateKeys() {
        var otherConstraint = mock(ServerErrorMessage.class);
        when(otherConstraint.getConstraint()).thenReturn("ux_other");
        return Stream.of(
                Arguments.of(new DuplicateKeyException("dup", new PSQLException(otherConstraint))),
                Arguments.of(new DuplicateKeyException("dup", new PSQLException("dup", PSQLState.UNIQUE_VIOLATION))),
                Arguments.of(new DuplicateKeyException("dup")));
    }

    @ParameterizedTest
    @MethodSource("unmappedDuplicateKeys")
    void rethrowsUnmappedDuplicateKeyExceptions_AC_002_11(DuplicateKeyException race) {
        when(codes.lockVerified(TOKEN_HASH, STORED)).thenReturn(Optional.of(verifiedCode()));
        doThrow(race).when(signups).insertPending("Acme", "acme", "acme.test", "alice@acme.test", true, STORED);

        assertThatThrownBy(() -> service.submit(TOKEN, new SignupSubmit("Acme", "acme")))
                .isSameAs(race);
        verify(codes, never()).consume(any(), any());
        verifyNoInteractions(outbox);
    }

    @ParameterizedTest
    @CsvSource(
            value = {"NULL, 0", "dead-token, 1"},
            nullValues = "NULL")
    void rejectsMissingOrDeadTokenOnSiteNameCheck_AC_002_3(String token, int lookupCalls) {
        assertThatThrownBy(() -> service.checkSiteName(token, "acme"))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(p.getBody().getProperties().get("params")).isEqualTo(Map.of("reason", "VERIFY_AGAIN"));
                });
        verify(codes, times(lookupCalls)).hasLiveToken(anyString(), any());
        verifyNoInteractions(limits, catalog, signups);
    }

    static Stream<Arguments> siteNameChecks() {
        return Stream.of(
                Arguments.of("Bad!", false, false, new SiteNameAnswer(false, "MSG126", List.of())),
                Arguments.of("admin", false, false, new SiteNameAnswer(false, "MSG139", List.of())),
                Arguments.of("acme", false, false, new SiteNameAnswer(true, null, List.of())),
                Arguments.of(
                        "acme-co",
                        true,
                        false,
                        new SiteNameAnswer(false, "MSG125", List.of("acme-co-vn", "acme-co2026", "acmeco"))),
                Arguments.of(
                        "acme-co",
                        false,
                        true,
                        new SiteNameAnswer(false, "MSG125", List.of("acme-co-vn", "acme-co2026", "acmeco"))));
    }

    @ParameterizedTest
    @MethodSource("siteNameChecks")
    void checksSiteNameAvailabilityAndSuggestions_AC_002_3(
            String siteName, boolean catalogTaken, boolean signupHeld, SiteNameAnswer expected) {
        when(codes.hasLiveToken(TOKEN_HASH, STORED)).thenReturn(true);
        if (catalogTaken) {
            when(catalog.findBySiteName(siteName)).thenReturn(Optional.of(workspace(siteName, "other.test")));
        }
        if (signupHeld) {
            when(signups.holdsSiteName(siteName)).thenReturn(true);
        }

        assertThat(service.checkSiteName(TOKEN, siteName)).isEqualTo(expected);
        verify(limits).siteCheck(TOKEN_HASH);
    }
}
