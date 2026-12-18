package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;

import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.service.impl.WorkspaceRules;

/** The format rules {@code create} checks before step 1 (Task 7b, STORY-013). Nothing is taken: the mock is empty. */
class WorkspaceRulesTest {

    private static final String SITE = "acme";
    private static final String EMAIL = "admin@acme.com";
    private static final String DOMAIN = "acme.com";
    private static final String COMPANY = "Acme";

    private final WorkspaceRules rules = new WorkspaceRules(mock(RegistryRepository.class));

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    @DisplayName("AC-013.2 refuses a missing site name")
    void refusesMissingSiteName_AC_013_2(String siteName) {
        WorkspaceRuleException refusal = refusal(() -> rules.check(siteName, EMAIL, DOMAIN, COMPANY));

        assertRefusal(refusal, "siteName");
        assertThat(refusal.getRule()).contains("RFC 1123");
    }

    @ParameterizedTest
    @MethodSource("invalidSiteNames")
    @DisplayName("AC-013.2 refuses a site name that is not an RFC 1123 label")
    void refusesSiteNameThatIsNotAnRfc1123Label_AC_013_2(String siteName) {
        WorkspaceRuleException refusal = refusal(() -> rules.check(siteName, EMAIL, DOMAIN, COMPANY));

        assertRefusal(refusal, "siteName");
        assertThat(refusal.getRule()).contains("RFC 1123");
    }

    static Stream<String> invalidSiteNames() {
        return Stream.of("-acme", "acme-", "ac_me", "ac.me", "acmé", "ac me", "a".repeat(64));
    }

    @ParameterizedTest
    @MethodSource("validValuesAtTheLimits")
    @DisplayName("AC-013.2 AC-013.4 AC-013.21 accepts valid values at the limits")
    void acceptsValidValuesAtTheLimits_AC_013_2_AC_013_4_AC_013_21(String siteName, String email, String domain) {
        assertThatCode(() -> rules.check(siteName, email, domain, COMPANY)).doesNotThrowAnyException();
    }

    static Stream<Arguments> validValuesAtTheLimits() {
        return Stream.of(
                arguments("a", EMAIL, DOMAIN),
                arguments("a1-b2", EMAIL, DOMAIN),
                arguments("a".repeat(63), EMAIL, DOMAIN),
                arguments(SITE, "first.last+tag@sub.acme.com.vn", "sub.acme.com.vn"),
                arguments(SITE, EMAIL, "ACME.Com"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "login", "api", "www", "grafana", "staging", "Admin"})
    @DisplayName("AC-013.3 refuses each reserved site name")
    void refusesEachReservedSiteName_AC_013_3(String siteName) {
        WorkspaceRuleException refusal = refusal(() -> rules.check(siteName, EMAIL, DOMAIN, COMPANY));

        assertRefusal(refusal, "siteName");
        assertThat(refusal.getRule()).containsIgnoringCase("reserved");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    @DisplayName("AC-013.4 refuses a missing email")
    void refusesMissingEmail_AC_013_4(String email) {
        assertRefusal(refusal(() -> rules.check(SITE, email, DOMAIN, COMPANY)), "email");
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "admin@", "@acme.com", "admin@@acme.com", "ad min@acme.com"})
    @DisplayName("AC-013.4 refuses an invalid email")
    void refusesInvalidEmail_AC_013_4(String email) {
        WorkspaceRuleException refusal = refusal(() -> rules.check(SITE, email, DOMAIN, COMPANY));

        assertRefusal(refusal, "email");
        // The bare word "admin" may appear in a rule text; a value with "@" is an address and must not.
        if (email.contains("@")) {
            assertThat(refusal.getMessage()).doesNotContainIgnoringCase(email);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    @DisplayName("AC-013.21 refuses a missing Google domain")
    void refusesMissingGoogleDomain_AC_013_21(String domain) {
        assertRefusal(refusal(() -> rules.check(SITE, EMAIL, domain, COMPANY)), "googleDomain");
    }

    @ParameterizedTest
    @MethodSource("invalidDomains")
    @DisplayName("AC-013.21 refuses an invalid Google domain")
    void refusesInvalidGoogleDomain_AC_013_21(String domain) {
        assertRefusal(refusal(() -> rules.check(SITE, EMAIL, domain, COMPANY)), "googleDomain");
    }

    static Stream<String> invalidDomains() {
        return Stream.of(
                "acme..com",
                "-acme.com",
                "acme-.com",
                "http://acme.com",
                "acme.com/",
                "admin@acme.com",
                "ac me.com",
                "a".repeat(64) + ".com");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    @DisplayName("AC-013.26 refuses a missing or blank company name")
    void refusesMissingOrBlankCompanyName_AC_013_26(String companyName) {
        assertRefusal(refusal(() -> rules.check(SITE, EMAIL, DOMAIN, companyName)), "companyName");
    }

    @Test
    @DisplayName("edge 119 accepts a company name of 200 characters after trimming")
    void acceptsCompanyNameOf200CharactersAfterTrimming_edge_119() {
        String companyName = "  " + "c".repeat(200) + "  ";

        assertThatCode(() -> rules.check(SITE, EMAIL, DOMAIN, companyName)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("edge 119 refuses a company name of 201 characters after trimming")
    void refusesCompanyNameOf201CharactersAfterTrimming_edge_119() {
        String companyName = "  " + "c".repeat(201) + "  ";

        assertRefusal(refusal(() -> rules.check(SITE, EMAIL, DOMAIN, companyName)), "companyName");
    }

    @ParameterizedTest(name = "refuses {4}")
    @MethodSource("invalidValuesInCheckOrder")
    @DisplayName("AC-013.13 checks site name, email, Google domain, company name in that order, one field per refusal")
    void checksTheFieldsInOrderOneFieldPerRefusal_AC_013_13(
            String siteName, String email, String domain, String companyName, String expectedField) {
        assertRefusal(refusal(() -> rules.check(siteName, email, domain, companyName)), expectedField);
    }

    static Stream<Arguments> invalidValuesInCheckOrder() {
        return Stream.of(
                arguments("ac_me", "admin@", "acme..com", "  ", "siteName"),
                arguments(SITE, "admin@", "acme..com", "  ", "email"),
                arguments(SITE, EMAIL, "acme..com", "  ", "googleDomain"),
                arguments(SITE, EMAIL, DOMAIN, "  ", "companyName"));
    }

    /** The refusal a call throws: it must be the {@code WorkspaceRuleException} itself, not a wrapper around it. */
    static WorkspaceRuleException refusal(ThrowingCallable call) {
        Throwable thrown = catchThrowable(call);
        assertThat(thrown).isInstanceOf(BusinessRuleException.class).isInstanceOf(WorkspaceRuleException.class);
        return (WorkspaceRuleException) thrown;
    }

    /** A refusal for which the SRS gives no message code. */
    private static void assertRefusal(WorkspaceRuleException refusal, String field) {
        assertThat(refusal.getField()).isEqualTo(field);
        assertThat(refusal.getCode()).isNull();
    }
}
