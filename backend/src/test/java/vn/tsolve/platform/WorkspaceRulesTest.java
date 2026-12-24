package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.service.impl.WorkspaceRules;

/** The format and uniqueness rules {@code create} checks before step 1 (Task 7b, STORY-013). */
class WorkspaceRulesTest {

    private static final String SITE = "acme";
    private static final String EMAIL = "admin@acme.com";
    private static final String DOMAIN = "acme.com";
    private static final String COMPANY = "Acme";

    private static final String RULE_SITE_FORMAT =
            "The site name must be an RFC 1123 label: 1 to 63 letters, digits or hyphens, "
                    + "with no hyphen first or last.";
    private static final String RULE_SITE_RESERVED = "The site name is reserved.";
    private static final String RULE_EMAIL = "The email is missing or not a valid email address.";
    private static final String RULE_DOMAIN = "The Google domain is missing or not a valid domain name.";
    private static final String RULE_COMPANY = "The company name must have 1 to 200 characters after trimming.";

    private final RegistryRepository registry = mock(RegistryRepository.class);
    private final WorkspaceRules rules = new WorkspaceRules(registry);

    @ParameterizedTest
    @MethodSource("validValuesAtTheLimits")
    @DisplayName("AC-013.2 AC-013.4 AC-013.21 edge 119 accepts valid values at the limits")
    void acceptsValidValuesAtTheLimits_AC_013_2_AC_013_4_AC_013_21_edge_119(
            String siteName, String email, String domain, String companyName) {
        assertThatCode(() -> rules.check(siteName, email, domain, companyName)).doesNotThrowAnyException();
    }

    static Stream<Arguments> validValuesAtTheLimits() {
        return Stream.of(
                arguments("a", EMAIL, DOMAIN, COMPANY),
                arguments("a1-b2", EMAIL, DOMAIN, COMPANY),
                arguments("a".repeat(63), EMAIL, DOMAIN, COMPANY),
                arguments(SITE, "first.last+tag@sub.acme.com.vn", "sub.acme.com.vn", COMPANY),
                arguments(SITE, EMAIL, "ACME.Com", COMPANY),
                arguments(SITE, EMAIL, DOMAIN, "  " + "c".repeat(200) + "  "));
    }

    @ParameterizedTest(name = "refuses {4}: {5}")
    @MethodSource("invalidValuesInOrder")
    @DisplayName("AC-013.2 AC-013.3 AC-013.4 AC-013.13 AC-013.21 AC-013.26 edge 119 refuses invalid or reserved "
            + "values in field order, one field per refusal")
    void refusesInvalidValuesInOrder_AC_013_2_AC_013_3_AC_013_4_AC_013_13_AC_013_21_AC_013_26_edge_119(
            String siteName,
            String email,
            String domain,
            String companyName,
            String expectedField,
            String expectedRule) {
        WorkspaceRuleException refusal = refusal(() -> rules.check(siteName, email, domain, companyName));

        assertThat(refusal.getField()).isEqualTo(expectedField);
        assertThat(refusal.getCode()).isNull();
        assertThat(refusal.getRule()).isEqualTo(expectedRule);
        assertThat(refusal.getMessage()).isEqualTo(expectedRule);
    }

    static Stream<Arguments> invalidValuesInOrder() {
        Stream<Arguments> badSite = Stream.of(
                        null, "", "   ", "-acme", "acme-", "ac_me", "ac.me", "acmé", "ac me", "a".repeat(64))
                .map(site -> arguments(site, EMAIL, DOMAIN, COMPANY, "siteName", RULE_SITE_FORMAT));
        Stream<Arguments> reservedSite = Stream.of("admin", "login", "api", "www", "grafana", "staging", "Admin")
                .map(site -> arguments(site, EMAIL, DOMAIN, COMPANY, "siteName", RULE_SITE_RESERVED));
        Stream<Arguments> badEmail = Stream.of(
                        null,
                        "",
                        "  ",
                        "admin",
                        "admin@",
                        "@acme.com",
                        "admin@@acme.com",
                        "ad min@acme.com",
                        "a".repeat(312) + "@acme.com")
                .map(email -> arguments(SITE, email, DOMAIN, COMPANY, "email", RULE_EMAIL));
        Stream<Arguments> badDomain = Stream.of(
                        null,
                        "",
                        "  ",
                        "acme..com",
                        "-acme.com",
                        "acme-.com",
                        "http://acme.com",
                        "acme.com/",
                        "admin@acme.com",
                        "ac me.com",
                        "a".repeat(64) + ".com",
                        ("a".repeat(62) + ".").repeat(4) + "com")
                .map(domain -> arguments(SITE, EMAIL, domain, COMPANY, "googleDomain", RULE_DOMAIN));
        Stream<Arguments> badCompany = Stream.of(null, "", "   ", "  " + "c".repeat(201) + "  ")
                .map(company -> arguments(SITE, EMAIL, DOMAIN, company, "companyName", RULE_COMPANY));
        Stream<Arguments> order = Stream.of(
                arguments("ac_me", "admin@", "acme..com", "  ", "siteName", RULE_SITE_FORMAT),
                arguments(SITE, "admin@", "acme..com", "  ", "email", RULE_EMAIL),
                arguments(SITE, EMAIL, "acme..com", "  ", "googleDomain", RULE_DOMAIN),
                arguments(SITE, EMAIL, DOMAIN, "  ", "companyName", RULE_COMPANY));
        return Stream.of(badSite, reservedSite, badEmail, badDomain, badCompany, order)
                .flatMap(stream -> stream);
    }

    @ParameterizedTest(name = "taken {1}")
    @MethodSource("takenValues")
    @DisplayName("AC-013.3 AC-013.5 AC-013.25 refuses already-taken site name, email and Google domain")
    void refusesAlreadyTakenValues_AC_013_3_AC_013_5_AC_013_25(
            Consumer<RegistryRepository> stubTaken,
            String expectedField,
            String expectedCode,
            String expectedRule,
            String expectedMessage) {
        stubTaken.accept(registry);

        WorkspaceRuleException refusal =
                refusal(() -> rules.check(" ACME ", " Admin@ACME.com ", " ACME.com ", COMPANY));

        assertThat(refusal.getField()).isEqualTo(expectedField);
        assertThat(refusal.getCode()).isEqualTo(expectedCode);
        assertThat(refusal.getRule()).isEqualTo(expectedRule);
        assertThat(refusal.getMessage()).isEqualTo(expectedMessage);
    }

    static Stream<Arguments> takenValues() {
        WorkspaceSummary existing = new WorkspaceSummary(
                UUID.randomUUID(),
                SITE,
                COMPANY,
                WorkspaceStatus.ACTIVE,
                DOMAIN,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
        return Stream.of(
                arguments(
                        (Consumer<RegistryRepository>)
                                reg -> when(reg.findBySiteName(SITE)).thenReturn(Optional.of(existing)),
                        "siteName",
                        null,
                        "The site name is taken by another Workspace.",
                        "The site name is taken by another Workspace."),
                arguments(
                        (Consumer<RegistryRepository>)
                                reg -> when(reg.emailOwner(EMAIL)).thenReturn(Optional.of(existing.id())),
                        "email",
                        "MSG155",
                        "The email belongs to another Workspace (GBR-16).",
                        "MSG155"),
                arguments(
                        (Consumer<RegistryRepository>)
                                reg -> when(reg.findByGoogleDomain(DOMAIN)).thenReturn(Optional.of(existing)),
                        "googleDomain",
                        "MSG138",
                        "The Google domain belongs to another Workspace.",
                        "MSG138"));
    }

    /** The refusal a call throws: it must be the {@code WorkspaceRuleException} itself, not a wrapper around it. */
    static WorkspaceRuleException refusal(ThrowingCallable call) {
        Throwable thrown = catchThrowable(call);
        assertThat(thrown).isInstanceOf(BusinessRuleException.class).isInstanceOf(WorkspaceRuleException.class);
        return (WorkspaceRuleException) thrown;
    }
}
