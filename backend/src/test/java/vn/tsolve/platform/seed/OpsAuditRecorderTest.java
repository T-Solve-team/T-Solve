package vn.tsolve.platform.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.OperatorAuditTrail;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;

/**
 * Task 29 (KAN-522): every {@code ops} command that reaches {@code WorkspaceProvisioning} is recorded in the Operator
 * Audit (AC-013.30, AC-013.31). The runner is driven with a mocked service and a fake trail.
 */
@ExtendWith(OutputCaptureExtension.class)
class OpsAuditRecorderTest {

    private static final String EMAIL_PATTERN = "[^\\s@]+@[^\\s@]+";

    private final WorkspaceProvisioning provisioning = mock(WorkspaceProvisioning.class);
    private final FakeTrail trail = new FakeTrail();

    @ParameterizedTest(name = "AC-013.30 {0}")
    @MethodSource("commands")
    @DisplayName("AC-013.30 each command records one Operator Audit entry with its result")
    void recordsOneEntryPerCommandWithItsResult_AC_013_30(
            String label, String[] args, Consumer<WorkspaceProvisioning> behaviour, String result, int exit) {
        behaviour.accept(provisioning);

        assertThat(run("hieu", args)).isEqualTo(exit);

        assertThat(trail.entries).containsExactly(new Entry("ops-script:hieu", args[0], "acme", result));
    }

    static Stream<Arguments> commands() {
        return Stream.of(
                Arguments.of("create done", create("admin@acme.test"), behaviour(p -> createSucceeds(p)), "DONE", 0),
                Arguments.of("suspend done", command("suspend"), behaviour(p -> {}), "DONE", 0),
                Arguments.of("reactivate done", command("reactivate"), behaviour(p -> {}), "DONE", 0),
                Arguments.of("resend-invitation done", command("resend-invitation"), behaviour(p -> {}), "DONE", 0),
                Arguments.of(
                        "suspend refused",
                        command("suspend"),
                        behaviour(p -> doThrow(refusal("siteName", "Workspace is already Suspended"))
                                .when(p)
                                .suspend("acme")),
                        "REFUSED: Workspace is already Suspended",
                        1),
                Arguments.of(
                        "create failed at a step",
                        create("admin@acme.test"),
                        behaviour(p ->
                                createThrows(p, new WorkspaceCreationFailedException(6, new IllegalStateException()))),
                        "FAILED: step 6",
                        1),
                Arguments.of(
                        "create checks failed",
                        create("admin@acme.test"),
                        behaviour(p ->
                                createThrows(p, new WorkspaceCreationFailedException(0, new IllegalStateException()))),
                        "FAILED: step 0",
                        1),
                Arguments.of(
                        "a message alone cannot identify a step",
                        create("admin@acme.test"),
                        behaviour(p -> createThrows(p, new IllegalStateException("failed at step 3"))),
                        "FAILED: step unknown",
                        1),
                Arguments.of(
                        "create failed with no step number",
                        create("admin@acme.test"),
                        behaviour(p -> createThrows(p, new IllegalStateException("no step here (test)"))),
                        "FAILED: step unknown",
                        1),
                Arguments.of(
                        "suspend failed",
                        command("suspend"),
                        behaviour(p -> doThrow(new IllegalStateException("database down (test)"))
                                .when(p)
                                .suspend("acme")),
                        "FAILED: suspend",
                        1));
    }

    @Test
    @DisplayName("AC-013.30 edge 62 a refused create records the rule and no email address")
    void refusedCreateRecordsTheRuleAndNoEmail_AC_013_30_edge_62(CapturedOutput output) {
        createThrows(provisioning, refusal("adminEmail", "email belongs to another Workspace (GBR-16)"));

        assertThat(run("hieu", create("owner@taken.test"))).isEqualTo(1);

        assertThat(trail.entries)
                .containsExactly(new Entry(
                        "ops-script:hieu", "create", "acme", "REFUSED: email belongs to another Workspace (GBR-16)"));
        Entry entry = trail.entries.getFirst();
        assertThat(List.of(entry.actor(), entry.action(), entry.siteName(), entry.result()))
                .allSatisfy(value -> assertThat(value)
                        .doesNotContainIgnoringCase("owner@taken.test")
                        .doesNotContainPattern(EMAIL_PATTERN));
        assertThat(output.getAll()).doesNotContainPattern(EMAIL_PATTERN);
    }

    @Test
    @DisplayName("edge 62 an email typed as the site or in the OS user is not recorded")
    void anEmailAsSiteOrUserIsNotRecorded_edge_62() {
        assertThat(run("hieu@corp.test", new String[] {"suspend", "--site", "Owner@x.test"}))
                .isZero();

        assertThat(trail.entries).containsExactly(new Entry("ops-script:hieu", "suspend", "(not a site name)", "DONE"));
        Entry entry = trail.entries.getFirst();
        assertThat(List.of(entry.actor(), entry.action(), entry.siteName(), entry.result()))
                .allSatisfy(value -> assertThat(value).doesNotContain("@"));
    }

    @ParameterizedTest(name = "edge 62 a site of {0} characters")
    @ValueSource(ints = {64, 70})
    @DisplayName("edge 62 a site longer than 63 characters is recorded as not a site name, never a cut prefix")
    void aTooLongSiteIsNotRecordedAsACutPrefix_edge_62(int length) {
        assertThat(run("hieu", new String[] {"suspend", "--site", "a".repeat(length)}))
                .isZero();

        assertThat(trail.entries).containsExactly(new Entry("ops-script:hieu", "suspend", "(not a site name)", "DONE"));
    }

    @ParameterizedTest(name = "AC-013.30 usage error: {0}")
    @MethodSource("usageErrors")
    @DisplayName("AC-013.30 a usage error records nothing and prints no audit message")
    void aUsageErrorRecordsNothing_AC_013_30(String label, String[] args, CapturedOutput output) {
        assertThat(run("hieu", args)).isEqualTo(2);

        verifyNoInteractions(provisioning);
        assertThat(trail.entries).isEmpty();
        assertThat(output.getAll()).doesNotContainIgnoringCase("Operator Audit");
    }

    static Stream<Arguments> usageErrors() {
        return Stream.of(
                Arguments.of("unknown command", new String[] {"delete", "--site", "acme"}),
                Arguments.of("missing --site", new String[] {"suspend"}),
                Arguments.of("missing option value", new String[] {"suspend", "--site"}),
                Arguments.of("repeated option", new String[] {"suspend", "--site", "acme", "--site", "other"}));
    }

    @Test
    @DisplayName("AC-013.30 a create with no --site records nothing and prints no audit message")
    void aCreateWithNoSiteRecordsNothing_AC_013_30(CapturedOutput output) {
        createThrows(provisioning, refusal("siteName", "site name is required"));
        String[] args = {
            "create", "--admin-email", "admin@acme.test", "--google-domain", "acme.test", "--company-name", "Acme Ltd"
        };

        assertThat(run("hieu", args)).isEqualTo(1);

        verify(provisioning).create(null, "admin@acme.test", "acme.test", "Acme Ltd");
        assertThat(trail.entries).isEmpty();
        assertThat(output.getAll()).doesNotContainIgnoringCase("Operator Audit");
    }

    @ParameterizedTest(name = "AC-013.31 edge 97 {0}")
    @MethodSource("recordFailures")
    @DisplayName("AC-013.31 edge 97 a failed record keeps the result, says so and exits non-zero")
    void aFailedRecordKeepsTheResultSaysSoAndExitsNonZero_AC_013_31_edge_97(
            String label,
            String[] args,
            Consumer<WorkspaceProvisioning> behaviour,
            Consumer<WorkspaceProvisioning> called,
            String commandLine,
            CapturedOutput output) {
        behaviour.accept(provisioning);
        trail.failure = new RuntimeException("catalog database down (test)");

        int exit = run("hieu", args);

        called.accept(verify(provisioning));
        verifyNoMoreInteractions(provisioning);
        assertThat(output.getAll()).contains(commandLine).containsIgnoringCase("not in the Operator Audit");
        assertThat(exit).isNotZero();
    }

    static Stream<Arguments> recordFailures() {
        return Stream.of(
                Arguments.of(
                        "create done",
                        create("admin@acme.test"),
                        behaviour(p -> createSucceeds(p)),
                        behaviour(p -> p.create("acme", "admin@acme.test", "acme.test", "Acme Ltd")),
                        "Workspace created: "),
                Arguments.of(
                        "suspend refused",
                        command("suspend"),
                        behaviour(p -> doThrow(refusal("siteName", "Workspace is already Suspended"))
                                .when(p)
                                .suspend("acme")),
                        behaviour(p -> p.suspend("acme")),
                        "Refused: "));
    }

    @ParameterizedTest(name = "edge 98 TSOLVE_OPS_ACTOR=[{0}] is refused")
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("edge 98 a missing or blank actor is refused before the command runs")
    void refusesWithoutAnActorBeforeTheCommand_edge_98(String actor) {
        int exit = run(actor, command("suspend"));

        verifyNoInteractions(provisioning);
        assertThat(trail.entries).isEmpty();
        assertThat(exit).isNotZero();
    }

    @Test
    @DisplayName("AC-013.30 WorkspaceProvisioning records no Operator Audit entry itself")
    void workspaceProvisioningRecordsNoOperatorAuditEntry_AC_013_30() {
        assertThat(WorkspaceProvisioningService.class.getDeclaredConstructors())
                .flatExtracting(constructor -> Arrays.asList(constructor.getParameterTypes()))
                .doesNotContain(OperatorAuditTrail.class);
        assertThat(WorkspaceProvisioningService.class.getDeclaredFields())
                .extracting(field -> field.getType().getName())
                .doesNotContain(OperatorAuditTrail.class.getName());
    }

    // --- helpers ---------------------------------------------------------------------------------------------------

    /** Runs the runner once with the given {@code TSOLVE_OPS_ACTOR} (null: not set) and returns its exit code. */
    private int run(String actor, String[] args) {
        var environment = new MockEnvironment();
        if (actor != null) {
            environment.withProperty("TSOLVE_OPS_ACTOR", actor);
        }
        List<Integer> exits = new ArrayList<>();
        new OpsRunner(provisioning, null, trail, environment, exits::add).run(new DefaultApplicationArguments(args));
        assertThat(exits).as("the runner exits exactly once").hasSize(1);
        return exits.getFirst();
    }

    private static String[] command(String name) {
        return new String[] {name, "--site", "acme"};
    }

    private static String[] create(String email) {
        return new String[] {
            "create",
            "--site",
            "acme",
            "--admin-email",
            email,
            "--google-domain",
            "acme.test",
            "--company-name",
            "Acme Ltd"
        };
    }

    private static Consumer<WorkspaceProvisioning> behaviour(Consumer<WorkspaceProvisioning> behaviour) {
        return behaviour;
    }

    private static void createSucceeds(WorkspaceProvisioning provisioning) {
        when(provisioning.create(any(), any(), any(), any()))
                .thenReturn(new WorkspaceSummary(
                        UUID.randomUUID(),
                        "acme",
                        "Acme Ltd",
                        WorkspaceStatus.ACTIVE,
                        "acme.test",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty()));
    }

    private static void createThrows(WorkspaceProvisioning provisioning, RuntimeException failure) {
        when(provisioning.create(any(), any(), any(), any())).thenThrow(failure);
    }

    private static WorkspaceRuleException refusal(String field, String rule) {
        return new WorkspaceRuleException(null, field, rule);
    }

    record Entry(String actor, String action, String siteName, String result) {}

    /** Keeps every call, or throws when {@code failure} is set. */
    static final class FakeTrail implements OperatorAuditTrail {

        final List<Entry> entries = new ArrayList<>();
        RuntimeException failure;

        @Override
        public void record(String actor, String action, String siteName, String result) {
            if (failure != null) {
                throw failure;
            }
            entries.add(new Entry(actor, action, siteName, result));
        }
    }
}
