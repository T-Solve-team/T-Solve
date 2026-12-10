package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static vn.tsolve.platform.WorkspaceRulesTest.refusal;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceRuleException;

/** The refusals of {@code create} (Task 7b, STORY-013), before step 1 and when a race is lost at step 4. */
@ExtendWith(OutputCaptureExtension.class)
class WorkspaceProvisioningRulesIT extends AbstractWorkspaceProvisioningIT {

    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final String ACME_EMAIL = "admin@acme.com";

    @BeforeEach
    void stubPorts() {
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(ADMIN_ID);
        // The Organization id is a unique Registry column, so every Workspace gets its own.
        when(signInProvisioner.provision(any(), any(), any()))
                .thenAnswer(inv -> Optional.of("org-" + inv.<UUID>getArgument(0)));
    }

    @ParameterizedTest(name = "{4}")
    @MethodSource("oneInvalidValuePerField")
    @DisplayName("AC-013.2 AC-013.4 AC-013.21 AC-013.26 a format refusal through create runs before step 1 and creates "
            + "nothing")
    void formatRefusalRunsBeforeStep1AndCreatesNothing_AC_013_2_AC_013_4_AC_013_21_AC_013_26(
            String siteName, String email, String domain, String companyName, String expectedField) {
        WorkspaceRuleException refusal = refusal(() -> service.create(siteName, email, domain, companyName));

        assertThat(refusal.getField()).isEqualTo(expectedField);
        assertThat(refusal.getCode()).isNull();
        verify(dbProvisioner, never()).createDatabase(any());
        verifyNoInteractions(signInProvisioner, firstAdminCreator, invitationJobQueue);
        assertThat(workspaceIds()).isEmpty();
        assertThat(emailClaims()).isEmpty();
        assertThat(provisionedDatabases()).isEmpty();
        assertThat(provisionedRoles()).isEmpty();
    }

    static Stream<Arguments> oneInvalidValuePerField() {
        return Stream.of(
                arguments(null, ACME_EMAIL, "acme.com", "Acme", "siteName"),
                arguments("acme", "admin@", "acme.com", "Acme", "email"),
                arguments("acme", ACME_EMAIL, "acme..com", "Acme", "googleDomain"),
                arguments("acme", ACME_EMAIL, "acme.com", "  ", "companyName"));
    }

    @Test
    @DisplayName("AC-013.3 AC-013.13 refuses the site name of another Workspace before step 1")
    void refusesSiteNameOfAnotherWorkspaceBeforeStep1_AC_013_3_AC_013_13() {
        WorkspaceSummary acme = createAcme();

        WorkspaceRuleException refusal = refusal(() -> service.create("acme", "admin@beta.com", "beta.com", "Beta"));
        // The email is taken too: the site name is checked first.
        WorkspaceRuleException withTakenEmail = refusal(() -> service.create("acme", ACME_EMAIL, "beta.com", "Beta"));

        for (WorkspaceRuleException each : List.of(refusal, withTakenEmail)) {
            assertThat(each.getField()).isEqualTo("siteName");
            assertThat(each.getCode()).isNull();
            assertThat(each.getRule()).containsIgnoringCase("taken");
        }
        assertNothingCreatedBeside(acme);
    }

    @Test
    @DisplayName("AC-013.5 refuses the email of another Workspace in another case with MSG155 before step 1")
    void refusesEmailOfAnotherWorkspaceWithMsg155BeforeStep1_AC_013_5(CapturedOutput output) {
        WorkspaceSummary acme = createAcme();

        WorkspaceRuleException refusal = refusal(() -> service.create("beta", " Admin@ACME.com ", "beta.com", "Beta"));

        assertThat(refusal.getCode()).isEqualTo("MSG155");
        assertThat(refusal.getField()).isEqualTo("email");
        assertThat(refusal.getRule()).contains("GBR-16").doesNotContainIgnoringCase(ACME_EMAIL);
        assertThat(refusal.getMessage()).doesNotContainIgnoringCase(ACME_EMAIL);
        assertThat(output.getAll()).doesNotContainIgnoringCase(ACME_EMAIL);
        assertNothingCreatedBeside(acme);
    }

    @Test
    @DisplayName("AC-013.25 refuses the Google domain of another Workspace in another case with MSG138 before step 1")
    void refusesGoogleDomainOfAnotherWorkspaceWithMsg138BeforeStep1_AC_013_25() {
        WorkspaceSummary acme = createAcme();

        WorkspaceRuleException refusal = refusal(() -> service.create("beta", "admin@beta.com", "ACME.Com", "Beta"));

        assertThat(refusal.getCode()).isEqualTo("MSG138");
        assertThat(refusal.getField()).isEqualTo("googleDomain");
        assertNothingCreatedBeside(acme);
    }

    @Test
    @DisplayName("AC-013.26 AC-013.21 two Workspaces with one company name are both created, stored trimmed, domain "
            + "lower-case")
    void twoWorkspacesWithOneCompanyNameAreBothCreated_AC_013_26_AC_013_21() {
        WorkspaceSummary one = service.create("acme-one", "admin@one.com", "Acme-One.COM", "  Acme Corp  ");
        WorkspaceSummary two = service.create("acme-two", "admin@two.com", "acme-two.com", "Acme Corp");

        assertThat(one.status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThat(two.status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThat(readRegistryRow(one.id()).companyName()).isEqualTo("Acme Corp");
        assertThat(readRegistryRow(two.id()).companyName()).isEqualTo("Acme Corp");
        assertThat(readRegistryRow(one.id()).googleDomain()).isEqualTo("acme-one.com");
    }

    @Test
    @DisplayName("AC-013.19 edge 58 race for one email: one created, the other refused with MSG155 at step 4 with no "
            + "provision call and nothing left")
    void raceForOneEmailRefusesTheLoserWithMsg155AtStep4_AC_013_19_edge_58(CapturedOutput output) {
        WorkspaceRuleException refusal = loseTheRaceToAcme("beta", ACME_EMAIL, "beta.com");

        assertThat(refusal.getCode()).isEqualTo("MSG155");
        assertThat(refusal.getField()).isEqualTo("email");
        StringWriter trace = new StringWriter();
        refusal.printStackTrace(new PrintWriter(trace));
        assertThat(trace.toString()).doesNotContainIgnoringCase(ACME_EMAIL);
        assertThat(refusal.getRule()).doesNotContainIgnoringCase(ACME_EMAIL);
        assertThat(output.getAll()).doesNotContainIgnoringCase(ACME_EMAIL);
    }

    @Test
    @DisplayName("AC-013.25 edge 118 race for one Google domain: one created, the other refused with MSG138 at step 4 "
            + "with no provision call and nothing left")
    void raceForOneGoogleDomainRefusesTheLoserWithMsg138AtStep4_AC_013_25_edge_118() {
        WorkspaceRuleException refusal = loseTheRaceToAcme("beta", "admin@beta.com", "acme.com");

        assertThat(refusal.getCode()).isEqualTo("MSG138");
        assertThat(refusal.getField()).isEqualTo("googleDomain");
    }

    @Test
    @DisplayName("edge 58 race for one site name: one created, the other refused at step 4 as taken with nothing left")
    void raceForOneSiteNameRefusesTheLoserAsTakenAtStep4_edge_58() {
        WorkspaceRuleException refusal = loseTheRaceToAcme("acme", "admin@beta.com", "beta.com");

        assertThat(refusal.getField()).isEqualTo("siteName");
        assertThat(refusal.getCode()).isNull();
        assertThat(refusal.getRule()).containsIgnoringCase("taken");
    }

    private WorkspaceSummary createAcme() {
        WorkspaceSummary acme = service.create("acme", ACME_EMAIL, "acme.com", "Acme");
        clearInvocations(dbProvisioner, signInProvisioner, firstAdminCreator, invitationJobQueue);
        return acme;
    }

    /**
     * Creates {@code acme} inside step 3 of another creation, after that one passed its checks, so its Registry insert
     * (step 4) hits a unique constraint. No threads: the race is the same on every run.
     */
    private WorkspaceRuleException loseTheRaceToAcme(String siteName, String email, String domain) {
        AtomicBoolean first = new AtomicBoolean(true);
        AtomicReference<UUID> loser = new AtomicReference<>();
        AtomicReference<WorkspaceSummary> winner = new AtomicReference<>();
        doAnswer(inv -> {
                    inv.callRealMethod();
                    if (first.compareAndSet(true, false)) {
                        loser.set(inv.getArgument(0));
                        winner.set(service.create("acme", ACME_EMAIL, "acme.com", "Acme"));
                    }
                    return null;
                })
                .when(dbProvisioner)
                .writeIdentity(any());

        WorkspaceRuleException refusal = refusal(() -> service.create(siteName, email, domain, "Beta"));

        UUID winnerId = winner.get().id();
        verify(registry, times(2)).insert(any());
        verify(signInProvisioner).provision(winnerId, "acme", "acme.com");
        verify(firstAdminCreator).createFirstAdmin(winnerId, ACME_EMAIL);
        verify(invitationJobQueue).queueFirstAdminInvitation(winnerId, ADMIN_ID);
        // Nothing else, so no provision and no remove for the loser.
        verifyNoMoreInteractions(signInProvisioner, firstAdminCreator, invitationJobQueue);
        assertThat(databaseOwner(expectedDbName(loser.get()))).isEmpty();
        assertThat(roleExists(expectedDbName(loser.get()))).isFalse();
        assertOnlyExists(winner.get());
        return refusal;
    }

    private void assertNothingCreatedBeside(WorkspaceSummary acme) {
        verify(dbProvisioner, never()).createDatabase(any());
        verifyNoInteractions(signInProvisioner, firstAdminCreator, invitationJobQueue);
        assertOnlyExists(acme);
    }

    private void assertOnlyExists(WorkspaceSummary acme) {
        assertThat(workspaceIds()).containsExactly(acme.id().toString());
        assertThat(emailClaims()).containsExactly(ACME_EMAIL + " " + acme.id());
        assertThat(provisionedDatabases()).containsExactly(expectedDbName(acme.id()));
        assertThat(provisionedRoles()).containsExactly(expectedDbName(acme.id()));
        assertThat(acme.status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThat(registry.findById(acme.id())).contains(acme);
    }

    private List<String> workspaceIds() {
        return registryColumn("SELECT workspace_id::text FROM tenant_workspace");
    }

    private List<String> emailClaims() {
        return registryColumn("SELECT email || ' ' || workspace_id::text FROM workspace_email");
    }

    private List<String> registryColumn(String query) {
        return JdbcClient.create(registryDataSource)
                .sql(query)
                .query(String.class)
                .list();
    }
}
