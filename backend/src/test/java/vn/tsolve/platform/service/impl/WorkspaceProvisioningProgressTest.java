package vn.tsolve.platform.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static vn.tsolve.platform.dto.ProvisioningReason.DATABASE_CREATE;
import static vn.tsolve.platform.dto.ProvisioningReason.DATABASE_WRITE;
import static vn.tsolve.platform.dto.ProvisioningReason.KEYCLOAK_NO_ANSWER;
import static vn.tsolve.platform.dto.ProvisioningReason.REFUSED;
import static vn.tsolve.platform.dto.ProvisioningReason.UNEXPECTED;
import static vn.tsolve.platform.dto.ProvisioningStep.CATALOG_RECORD;
import static vn.tsolve.platform.dto.ProvisioningStep.CHECKS;
import static vn.tsolve.platform.dto.ProvisioningStep.DATABASE;
import static vn.tsolve.platform.dto.ProvisioningStep.FIRST_ADMIN_ACCOUNT;
import static vn.tsolve.platform.dto.ProvisioningStep.INVITATION_EMAIL;
import static vn.tsolve.platform.dto.ProvisioningStep.SIGN_IN_SETUP;
import static vn.tsolve.platform.dto.ProvisioningStep.TABLES;
import static vn.tsolve.platform.dto.ProvisioningStep.WORKSPACE_IDENTITY;

import java.lang.reflect.Method;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import liquibase.exception.LiquibaseException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.client.ResourceAccessException;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.dto.ProvisioningReason;
import vn.tsolve.platform.dto.ProvisioningStep;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.ProvisioningProgress;
import vn.tsolve.platform.tenantdb.TenantDatabaseProvisioner;
import vn.tsolve.platform.tenantdb.TenantMigrator;

/** KAN-725: names, progress reports and log lines of the provisioning steps (AC-013.32 to AC-013.36). */
@ExtendWith(OutputCaptureExtension.class)
class WorkspaceProvisioningProgressTest {

    private static final String REFERENCE = "3f2b8c1a-9d4e-4f6b-8a7c-1e5d2b9c0a44";
    private static final String EMAIL = "owner@secret-domain.test";
    private static final String DOMAIN = "secret-domain.test";
    private static final String PASSWORD = "Gen-Passw0rd-9f3a";
    private static final String JDBC_URL = "jdbc:postgresql://db.internal:5432/ws_secret";
    private static final String TOKEN = "eyJhbGciOiJ-secret-token";
    private static final String SECRET_MESSAGE =
            "boom " + EMAIL + " " + DOMAIN + " " + JDBC_URL + " " + TOKEN + " " + PASSWORD;

    private final TenantDatabaseProvisioner dbProvisioner = mock(TenantDatabaseProvisioner.class);
    private final TenantMigrator migrator = mock(TenantMigrator.class);
    private final RegistryRepository registry = mock(RegistryRepository.class);
    private final PasswordCipher cipher = mock(PasswordCipher.class);
    private final TenantPoolRegistry poolRegistry = mock(TenantPoolRegistry.class);
    private final WorkspaceSignInProvisioner signIn = mock(WorkspaceSignInProvisioner.class);
    private final FirstAdminCreator firstAdminCreator = mock(FirstAdminCreator.class);
    private final InvitationJobQueue invitationQueue = mock(InvitationJobQueue.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final UUID adminAccountId = UUID.randomUUID();
    private String siteName = "acme";

    private final WorkspaceProvisioningService service = new WorkspaceProvisioningService(
            dbProvisioner,
            migrator,
            registry,
            cipher,
            poolRegistry,
            signIn,
            firstAdminCreator,
            invitationQueue,
            new ThreadLocalTenantContext(id -> true),
            transactionManager,
            mock(ApplicationEventPublisher.class));

    WorkspaceProvisioningProgressTest() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(dbProvisioner.databaseName(any())).thenReturn("ws_db");
        when(dbProvisioner.createDatabase(any())).thenReturn(PASSWORD);
        when(migrator.apply(any())).thenReturn("1");
        when(cipher.encrypt(any(), any())).thenReturn("encrypted");
        when(signIn.provision(any(), any(), any())).thenReturn(Optional.of("org-1"));
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(adminAccountId);
        when(registry.findById(any())).thenAnswer(call -> Optional.of(summaryOf(call.getArgument(0))));
    }

    @Test
    @DisplayName("AC-013.32 names the steps by number")
    void namesTheStepsByNumber_AC_013_32() {
        assertThat(ProvisioningStep.values())
                .extracting(ProvisioningStep::number, ProvisioningStep::label)
                .containsExactly(
                        tuple(0, "Checks"),
                        tuple(1, "Database"),
                        tuple(2, "Tables"),
                        tuple(3, "Workspace identity"),
                        tuple(4, "Catalog record"),
                        tuple(5, "Sign-in setup"),
                        tuple(6, "First Admin account"),
                        tuple(7, "Invitation email"));
    }

    @Test
    @DisplayName("AC-013.33 reports every step when it starts and when it ends, around its work")
    void reportsEveryStepStartAndEnd_AC_013_33() {
        var recording = new Recording();
        ProvisioningProgress progress = spy(recording);

        create(progress);

        assertThat(recording.calls).containsExactlyElementsOf(successCalls());
        InOrder order =
                inOrder(progress, registry, dbProvisioner, migrator, signIn, firstAdminCreator, invitationQueue);
        order.verify(progress).started(CHECKS);
        order.verify(registry).findBySiteName(any());
        order.verify(progress).done(CHECKS);
        order.verify(progress).started(DATABASE);
        order.verify(dbProvisioner).createDatabase(any());
        order.verify(progress).done(DATABASE);
        order.verify(progress).started(TABLES);
        order.verify(migrator).apply(any());
        order.verify(progress).done(TABLES);
        order.verify(progress).started(WORKSPACE_IDENTITY);
        order.verify(dbProvisioner).writeIdentity(any());
        order.verify(progress).done(WORKSPACE_IDENTITY);
        order.verify(progress).started(CATALOG_RECORD);
        order.verify(registry).insert(any());
        order.verify(progress).done(CATALOG_RECORD);
        order.verify(progress).started(SIGN_IN_SETUP);
        order.verify(signIn).provision(any(), any(), any());
        order.verify(registry).updateKeycloakOrganizationId(any(), any());
        order.verify(progress).done(SIGN_IN_SETUP);
        order.verify(progress).started(FIRST_ADMIN_ACCOUNT);
        order.verify(firstAdminCreator).createFirstAdmin(any(), any());
        order.verify(registry).updateFirstAdminAccountId(any(), any());
        order.verify(progress).done(FIRST_ADMIN_ACCOUNT);
        order.verify(progress).started(INVITATION_EMAIL);
        order.verify(invitationQueue).queueFirstAdminInvitation(any(), any());
        order.verify(progress).done(INVITATION_EMAIL);
    }

    @Test
    @DisplayName("AC-013.33 a failed invitation queue is a failed step that undoes nothing")
    void failedInvitationQueueIsAFailedStep_AC_013_33() {
        doThrow(new IllegalStateException("queue down")).when(invitationQueue).queueFirstAdminInvitation(any(), any());
        var progress = new Recording();

        WorkspaceSummary summary = create(progress);

        assertThat(summary).isEqualTo(summaryOf(summary.id()));
        List<String> expected = successCalls();
        expected.set(expected.size() - 1, "failed INVITATION_EMAIL UNEXPECTED");
        assertThat(progress.calls).containsExactlyElementsOf(expected);
        verifyNothingUndone();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failures")
    @DisplayName("AC-013.33 chooses the reason for each failure")
    void choosesTheReasonForEachFailure_AC_013_33(
            String label,
            ProvisioningStep step,
            ProvisioningReason reason,
            Consumer<WorkspaceProvisioningProgressTest> arrange) {
        arrange.accept(this);
        var progress = new Recording();

        assertThatThrownBy(() -> create(progress))
                .isInstanceOf(
                        reason == REFUSED ? WorkspaceRuleException.class : WorkspaceCreationFailedException.class);

        List<String> expected = new ArrayList<>(successCalls().subList(0, step.number() * 2 + 1));
        expected.add("failed " + step.name() + " " + reason);
        assertThat(progress.calls).containsExactlyElementsOf(expected);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                failure("invalid site name", CHECKS, REFUSED, t -> t.siteName = "-bad"),
                failure("Registry check fails", CHECKS, UNEXPECTED, t -> when(t.registry.findBySiteName(any()))
                        .thenThrow(new DataAccessResourceFailureException("down"))),
                failure("createDatabase fails", DATABASE, DATABASE_CREATE, t -> when(t.dbProvisioner.createDatabase(
                                any()))
                        .thenThrow(new IllegalStateException("cannot create"))),
                failure("changelog fails", TABLES, DATABASE_CREATE, t -> when(t.migrator.apply(any()))
                        .thenThrow(new IllegalStateException("migration", new LiquibaseException("bad")))),
                failure("writeIdentity fails", WORKSPACE_IDENTITY, DATABASE_CREATE, t -> doThrow(
                                new IllegalStateException("identity"))
                        .when(t.dbProvisioner)
                        .writeIdentity(any())),
                failure("catalog insert rejected", CATALOG_RECORD, DATABASE_WRITE, t -> doThrow(
                                new DataIntegrityViolationException("check"))
                        .when(t.registry)
                        .insert(any())),
                failure("lost race on the email", CATALOG_RECORD, REFUSED, t -> doThrow(
                                duplicateKey("workspace_email_pkey"))
                        .when(t.registry)
                        .insert(any())),
                failure("password encryption fails", CATALOG_RECORD, UNEXPECTED, t -> when(t.cipher.encrypt(
                                any(), any()))
                        .thenThrow(new IllegalStateException("cipher"))),
                failure(
                        "database down at the catalog insert",
                        CATALOG_RECORD,
                        DATABASE_WRITE,
                        t -> when(t.transactionManager.getTransaction(any()))
                                .thenThrow(new CannotCreateTransactionException("down"))
                                .thenReturn(new SimpleTransactionStatus())),
                failure(
                        "Keycloak refuses the connection",
                        SIGN_IN_SETUP,
                        KEYCLOAK_NO_ANSWER,
                        t -> when(t.signIn.provision(any(), any(), any()))
                                .thenThrow(new ResourceAccessException("no answer", new ConnectException("refused")))),
                failure("Keycloak times out", SIGN_IN_SETUP, KEYCLOAK_NO_ANSWER, t -> when(t.signIn.provision(
                                any(), any(), any()))
                        .thenThrow(new IllegalStateException(
                                "outer", new RuntimeException("inner", new SocketTimeoutException("timeout"))))),
                failure("Keycloak answers with an error", SIGN_IN_SETUP, UNEXPECTED, t -> when(t.signIn.provision(
                                any(), any(), any()))
                        .thenThrow(new IllegalStateException("409"))),
                failure(
                        "database down at the organization id write",
                        SIGN_IN_SETUP,
                        DATABASE_WRITE,
                        t -> when(t.transactionManager.getTransaction(any()))
                                .thenReturn(new SimpleTransactionStatus())
                                .thenThrow(
                                        new CannotCreateTransactionException("down", new ConnectException("refused")))
                                .thenReturn(new SimpleTransactionStatus())),
                failure(
                        "first Admin write fails",
                        FIRST_ADMIN_ACCOUNT,
                        DATABASE_WRITE,
                        t -> when(t.firstAdminCreator.createFirstAdmin(any(), any()))
                                .thenThrow(new DataAccessResourceFailureException("down"))),
                failure(
                        "first Admin creation fails",
                        FIRST_ADMIN_ACCOUNT,
                        UNEXPECTED,
                        t -> when(t.firstAdminCreator.createFirstAdmin(any(), any()))
                                .thenThrow(new IllegalStateException("bug"))));
    }

    @Test
    @DisplayName("AC-013.33 a failure is reported as a reason, never as a message")
    void reportsNoErrorMessage_AC_013_33() {
        assertThat(ProvisioningReason.values())
                .containsExactlyInAnyOrder(DATABASE_CREATE, DATABASE_WRITE, KEYCLOAK_NO_ANSWER, REFUSED, UNEXPECTED);
        assertThat(Arrays.stream(ProvisioningProgress.class.getDeclaredMethods())
                        .filter(method -> method.getName().equals("failed"))
                        .map(Method::getParameterTypes))
                .containsExactly(new Class<?>[] {ProvisioningStep.class, ProvisioningReason.class});
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("undoFailures")
    @DisplayName("AC-013.34 reports parts left behind when a part of the undo fails")
    void reportsLeftoverWhenUndoFails_AC_013_34(String label, Consumer<WorkspaceProvisioningProgressTest> breakUndo) {
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenThrow(new IllegalStateException("bug"));
        breakUndo.accept(this);
        var progress = new Recording();

        assertThatThrownBy(() -> create(progress)).isInstanceOf(WorkspaceCreationFailedException.class);

        assertThat(progress.calls).contains("leftBehind", "failed FIRST_ADMIN_ACCOUNT UNEXPECTED");
        verifyEveryUndoPartRan();
    }

    static Stream<Arguments> undoFailures() {
        var failure = new IllegalStateException("undo failed");
        return Stream.of(
                undoFailure(
                        "catalog delete", t -> doThrow(failure).when(t.registry).deleteWorkspace(any())),
                undoFailure(
                        "pool eviction",
                        t -> doThrow(failure).when(t.poolRegistry).evict(any())),
                undoFailure(
                        "sign-in removal", t -> doThrow(failure).when(t.signIn).remove(any())),
                undoFailure(
                        "database drop",
                        t -> doThrow(failure).when(t.dbProvisioner).drop(any())));
    }

    @Test
    @DisplayName("AC-013.35 a receiver that throws changes nothing about a creation")
    void throwingReceiverChangesNothing_AC_013_35() {
        WorkspaceSummary summary = create(throwingReceiver());

        assertThat(summary).isEqualTo(summaryOf(summary.id()));
        verify(invitationQueue, times(1)).queueFirstAdminInvitation(summary.id(), adminAccountId);
        verifyNothingUndone();
    }

    @Test
    @DisplayName("AC-013.35 a receiver that throws keeps the failure and the undo")
    void throwingReceiverKeepsTheFailureAndTheUndo_AC_013_35() {
        var undoFailure = new IllegalStateException("drop failed");
        when(signIn.provision(any(), any(), any())).thenThrow(new IllegalStateException("409"));
        doThrow(undoFailure).when(dbProvisioner).drop(any());

        assertThatThrownBy(() -> create(throwingReceiver()))
                .isInstanceOfSatisfying(WorkspaceCreationFailedException.class, thrown -> {
                    assertThat(thrown.step()).isEqualTo(5);
                    assertThat(thrown.getSuppressed()).containsExactly(undoFailure);
                });
        verifyEveryUndoPartRan();

        var refusal = new WorkspaceRuleException(null, "siteName", "taken");
        when(registry.findBySiteName(any())).thenThrow(refusal);

        assertThatThrownBy(() -> create(throwingReceiver())).isSameAs(refusal);
    }

    @Test
    @DisplayName("AC-013.36 logs one line for each start and end with the reference, step and outcome")
    void logLineCarriesReferenceStepAndOutcome_AC_013_36(CapturedOutput output) {
        create(new Recording());

        List<String> lines = refLines(output.getAll());
        assertThat(lines).hasSize(16).allSatisfy(line -> assertThat(line).contains("ref=" + REFERENCE + " "));
        for (ProvisioningStep step : ProvisioningStep.values()) {
            List<String> ofStep = lines.stream()
                    .filter(line -> line.contains("step=\"" + step.label() + "\""))
                    .toList();
            assertThat(ofStep).hasSize(2);
            assertThat(ofStep.get(0))
                    .contains("outcome=started")
                    .doesNotContain("durationMs=")
                    .doesNotContain("error=");
            assertThat(ofStep.get(1)).contains("outcome=done").containsPattern("durationMs=\\d+");
        }

        int before = output.getAll().length();
        when(signIn.provision(any(), any(), any()))
                .thenThrow(new ResourceAccessException("no answer", new ConnectException("refused")));

        assertThatThrownBy(() -> create(new Recording())).isInstanceOf(WorkspaceCreationFailedException.class);

        assertThat(refLines(output.getAll().substring(before)))
                .filteredOn(line -> line.contains("step=\"Sign-in setup\"") && line.contains("outcome=failed"))
                .singleElement()
                .satisfies(line ->
                        assertThat(line).containsPattern("durationMs=\\d+").contains("ResourceAccessException"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("secretFailures")
    @DisplayName("AC-013.36 the log holds no email, domain, password, token, connection detail or message")
    void logLineHoldsNoEmailOrMessage_AC_013_36(
            String label,
            Consumer<WorkspaceProvisioningProgressTest> arrange,
            boolean receiverThrows,
            CapturedOutput output) {
        arrange.accept(this);
        ProvisioningProgress progress = receiverThrows ? throwingReceiver() : new Recording();

        try {
            service.create(siteName, EMAIL, DOMAIN, "Acme Co", progress);
        } catch (RuntimeException expected) {
            // Only the log matters here.
        }

        assertThat(refLines(output.getAll())).isNotEmpty();
        assertThat(output.getAll()).doesNotContain(SECRET_MESSAGE, EMAIL, DOMAIN, PASSWORD, JDBC_URL, TOKEN);
    }

    static Stream<Arguments> secretFailures() {
        var failure = new IllegalStateException(SECRET_MESSAGE);
        return Stream.of(
                secretFailure(
                        "step 1",
                        t -> when(t.dbProvisioner.createDatabase(any())).thenThrow(failure),
                        false),
                secretFailure("step 4", t -> doThrow(failure).when(t.registry).insert(any()), false),
                secretFailure(
                        "step 5",
                        t -> when(t.signIn.provision(any(), any(), any())).thenThrow(failure),
                        false),
                secretFailure(
                        "step 6",
                        t -> when(t.firstAdminCreator.createFirstAdmin(any(), any()))
                                .thenThrow(failure),
                        false),
                secretFailure(
                        "step 7",
                        t -> doThrow(failure).when(t.invitationQueue).queueFirstAdminInvitation(any(), any()),
                        false),
                secretFailure("throwing receiver", t -> {}, true));
    }

    @Test
    @DisplayName("AC-013.36 the reference is the Workspace id without a receiver")
    void referenceIsTheWorkspaceIdWithoutAReceiver_AC_013_36(CapturedOutput output) {
        WorkspaceSummary summary = service.create(siteName, EMAIL, DOMAIN, "Acme Co");

        assertThat(summary).isEqualTo(summaryOf(summary.id()));
        assertThat(refLines(output.getAll())).hasSize(16).allSatisfy(line -> assertThat(line)
                .contains("ref=" + summary.id() + " "));
    }

    private WorkspaceSummary create(ProvisioningProgress progress) {
        return service.create(siteName, EMAIL, DOMAIN, "Acme Co", progress);
    }

    private static WorkspaceSummary summaryOf(UUID id) {
        return new WorkspaceSummary(
                id,
                "acme",
                "Acme Co",
                WorkspaceStatus.ACTIVE,
                DOMAIN,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    private static List<String> successCalls() {
        var calls = new ArrayList<String>();
        for (ProvisioningStep step : ProvisioningStep.values()) {
            calls.add("started " + step.name());
            calls.add("done " + step.name());
        }
        return calls;
    }

    private static List<String> refLines(String output) {
        return output.lines().filter(line -> line.contains("ref=")).toList();
    }

    private void verifyNothingUndone() {
        verify(registry, never()).deleteWorkspace(any());
        verify(poolRegistry, never()).evict(any());
        verify(signIn, never()).remove(any());
        verify(dbProvisioner, never()).drop(any());
    }

    private void verifyEveryUndoPartRan() {
        verify(registry).deleteWorkspace(any());
        verify(poolRegistry).evict(any());
        verify(signIn).remove(any());
        verify(dbProvisioner).drop(any());
    }

    private static ProvisioningProgress throwingReceiver() {
        return mock(ProvisioningProgress.class, call -> {
            throw new IllegalStateException(SECRET_MESSAGE);
        });
    }

    private static Arguments failure(
            String label,
            ProvisioningStep step,
            ProvisioningReason reason,
            Consumer<WorkspaceProvisioningProgressTest> arrange) {
        return arguments(label, step, reason, arrange);
    }

    private static Arguments undoFailure(String label, Consumer<WorkspaceProvisioningProgressTest> arrange) {
        return arguments(label, arrange);
    }

    private static Arguments secretFailure(
            String label, Consumer<WorkspaceProvisioningProgressTest> arrange, boolean receiverThrows) {
        return arguments(label, arrange, receiverThrows);
    }

    private static DuplicateKeyException duplicateKey(String constraint) {
        ServerErrorMessage error = mock(ServerErrorMessage.class);
        when(error.getConstraint()).thenReturn(constraint);
        PSQLException psql = mock(PSQLException.class);
        when(psql.getServerErrorMessage()).thenReturn(error);
        return new DuplicateKeyException("duplicate key", psql);
    }

    private static class Recording implements ProvisioningProgress {
        final List<String> calls = new ArrayList<>();

        @Override
        public String reference() {
            return REFERENCE;
        }

        @Override
        public void started(ProvisioningStep step) {
            calls.add("started " + step.name());
        }

        @Override
        public void done(ProvisioningStep step) {
            calls.add("done " + step.name());
        }

        @Override
        public void failed(ProvisioningStep step, ProvisioningReason reason) {
            calls.add("failed " + step.name() + " " + reason);
        }

        @Override
        public void leftBehind() {
            calls.add("leftBehind");
        }
    }
}
