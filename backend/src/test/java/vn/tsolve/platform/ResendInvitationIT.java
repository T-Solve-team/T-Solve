package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.registry.RegistryRepository.NewWorkspace;

/** Resending the first-Admin invitation (Task 28, STORY-013): the two ports are doubles, the Registry is real. */
@ExtendWith(OutputCaptureExtension.class)
class ResendInvitationIT extends AbstractWorkspaceProvisioningIT {

    private static final String SITE = "acme";
    private static final String EMAIL = "admin@acme.test";
    private static final UUID ACCOUNT = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");

    @Test
    @DisplayName("AC-013.27 AC-013.17 not signed in: one more job with the Workspace id and the recorded Account id, "
            + "nothing else changed")
    void queuesOneMoreInvitationWithTheTwoIds_AC_013_27() {
        UUID workspaceId = seedWithAdmin(WorkspaceStatus.ACTIVE);
        Snapshot before = snapshot();

        service.resendFirstAdminInvitation(SITE);

        verify(invitationJobQueue).queueFirstAdminInvitation(workspaceId, ACCOUNT);
        verifyNoMoreInteractions(invitationJobQueue);
        assertNothingElseChanged(before);
    }

    @Test
    @DisplayName("AC-013.28 the first Admin has signed in: refused with MSG140 and nothing queued")
    void refusesWithMsg140WhenTheFirstAdminHasSignedIn_AC_013_28() {
        UUID workspaceId = seedWithAdmin(WorkspaceStatus.ACTIVE);
        when(firstAdminCreator.hasSignedIn(workspaceId, ACCOUNT)).thenReturn(true);
        Snapshot before = snapshot();

        assertThatThrownBy(() -> service.resendFirstAdminInvitation(SITE))
                .isInstanceOfSatisfying(BusinessRuleException.class, refusal -> assertThat(refusal.getCode())
                        .isEqualTo("MSG140"));

        verifyNoInteractions(invitationJobQueue);
        assertNothingElseChanged(before);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noSuchAdmin")
    @DisplayName("AC-013.28 no Workspace or no recorded first Admin: refused on siteName and nothing queued")
    void refusesOnSiteNameWhenNoWorkspaceOrNoRecordedAdmin_AC_013_28(
            String label, boolean recordedAdmin, String siteName) {
        if (recordedAdmin) {
            seedWithAdmin(WorkspaceStatus.ACTIVE);
        } else {
            seed(WorkspaceStatus.ACTIVE);
        }
        Snapshot before = snapshot();

        assertThatThrownBy(() -> service.resendFirstAdminInvitation(siteName))
                .isInstanceOfSatisfying(BusinessRuleException.class, refusal -> assertThat(refusal.getField())
                        .isEqualTo("siteName"));

        verify(firstAdminCreator, never()).hasSignedIn(any(), any());
        verifyNoInteractions(invitationJobQueue);
        assertNothingElseChanged(before);
    }

    static Stream<Arguments> noSuchAdmin() {
        return Stream.of(
                Arguments.of("unknown site", true, "nobody"),
                Arguments.of("no recorded first Admin", false, SITE),
                Arguments.of("site null", true, null),
                Arguments.of("site blank", true, "  "));
    }

    @ParameterizedTest(name = "{0}, signed in = {1}")
    @MethodSource("statuses")
    @DisplayName("AC-013.29 hasSignedIn is asked inside runIn with the recorded ids, also for a Suspended Workspace")
    void asksHasSignedInInsideRunInAlsoWhenSuspended_AC_013_29(WorkspaceStatus status, boolean signedIn) {
        UUID workspaceId = seedWithAdmin(status);
        List<Optional<UUID>> boundDuringCall = new ArrayList<>();
        doAnswer(call -> {
                    boundDuringCall.add(tenantContext.currentWorkspaceId());
                    return signedIn;
                })
                .when(firstAdminCreator)
                .hasSignedIn(any(), any());
        Snapshot before = snapshot();

        if (signedIn) {
            assertThatThrownBy(() -> service.resendFirstAdminInvitation(SITE))
                    .isInstanceOfSatisfying(BusinessRuleException.class, refusal -> assertThat(refusal.getCode())
                            .isEqualTo("MSG140"));
            verifyNoInteractions(invitationJobQueue);
        } else {
            service.resendFirstAdminInvitation(SITE);
            verify(invitationJobQueue).queueFirstAdminInvitation(workspaceId, ACCOUNT);
            verifyNoMoreInteractions(invitationJobQueue);
        }

        verify(firstAdminCreator).hasSignedIn(workspaceId, ACCOUNT);
        assertThat(boundDuringCall).containsExactly(Optional.of(workspaceId));
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
        assertNothingElseChanged(before);
    }

    static Stream<Arguments> statuses() {
        return Stream.of(
                Arguments.of(WorkspaceStatus.ACTIVE, false),
                Arguments.of(WorkspaceStatus.SUSPENDED, false),
                Arguments.of(WorkspaceStatus.SUSPENDED, true));
    }

    @Test
    @DisplayName("AC-013.18 edge 62 a queue failure reaches the caller, keeps everything and no log holds the email")
    void aQueueFailureReachesTheCallerKeepsEverythingAndLogsNoEmail_AC_013_18_edge_62(CapturedOutput output) {
        UUID workspaceId = seedWithAdmin(WorkspaceStatus.ACTIVE);
        doThrow(new IllegalStateException("Jobs database unreachable"))
                .doNothing()
                .when(invitationJobQueue)
                .queueFirstAdminInvitation(workspaceId, ACCOUNT);
        Snapshot before = snapshot();

        assertThatThrownBy(() -> service.resendFirstAdminInvitation(SITE))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(BusinessRuleException.class);
        assertNothingElseChanged(before);

        service.resendFirstAdminInvitation(SITE);

        verify(invitationJobQueue, times(2)).queueFirstAdminInvitation(workspaceId, ACCOUNT);
        assertThat(output.getAll()).doesNotContainIgnoringCase(EMAIL);
    }

    @Test
    @DisplayName("edge 95 AC-013.28 an Admin who signs in between two resends gets MSG140 on the second")
    void anAdminWhoSignsInBetweenTwoResendsGetsMsg140_edge_95() {
        UUID workspaceId = seedWithAdmin(WorkspaceStatus.ACTIVE);
        when(firstAdminCreator.hasSignedIn(workspaceId, ACCOUNT)).thenReturn(false, true);

        service.resendFirstAdminInvitation(SITE);

        assertThatThrownBy(() -> service.resendFirstAdminInvitation(SITE))
                .isInstanceOfSatisfying(BusinessRuleException.class, refusal -> assertThat(refusal.getCode())
                        .isEqualTo("MSG140"));
        verify(invitationJobQueue).queueFirstAdminInvitation(workspaceId, ACCOUNT);
        verifyNoMoreInteractions(invitationJobQueue);
    }

    @Test
    @DisplayName("edge 96 AC-013.27 two resends queue two jobs, each with the two ids only")
    void twoResendsQueueTwoJobsEachWithTheTwoIdsOnly_edge_96() {
        UUID workspaceId = seedWithAdmin(WorkspaceStatus.ACTIVE);

        service.resendFirstAdminInvitation(SITE);
        service.resendFirstAdminInvitation(SITE);

        verify(invitationJobQueue, times(2)).queueFirstAdminInvitation(workspaceId, ACCOUNT);
        verifyNoMoreInteractions(invitationJobQueue);
    }

    @Test
    @DisplayName("AC-013.27 AC-013.29 a failing hasSignedIn queues nothing and releases the binding")
    void aFailingHasSignedInQueuesNothing_AC_013_27_AC_013_29() {
        UUID workspaceId = seedWithAdmin(WorkspaceStatus.ACTIVE);
        when(firstAdminCreator.hasSignedIn(workspaceId, ACCOUNT))
                .thenThrow(new IllegalStateException("Account not found"));
        Snapshot before = snapshot();

        assertThatThrownBy(() -> service.resendFirstAdminInvitation(SITE)).isInstanceOf(RuntimeException.class);

        verifyNoInteractions(invitationJobQueue);
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
        assertNothingElseChanged(before);
    }

    // --- helpers ---------------------------------------------------------------------------------------------------

    private UUID seed(WorkspaceStatus status) {
        UUID id = UUID.randomUUID();
        String name = "seeded_" + id.toString().replace("-", "");
        registry.insert(new NewWorkspace(
                id,
                SITE,
                "Acme Ltd",
                status,
                name,
                name,
                cipher.encrypt(id, "unused-runtime-password"),
                "1",
                "acme.test",
                EMAIL));
        return id;
    }

    private UUID seedWithAdmin(WorkspaceStatus status) {
        UUID id = seed(status);
        registry.updateFirstAdminAccountId(id, ACCOUNT);
        return id;
    }

    private Snapshot snapshot() {
        JdbcClient jdbc = JdbcClient.create(registryDataSource);
        return new Snapshot(
                jdbc.sql("SELECT * FROM tenant_workspace").query().listOfRows(),
                jdbc.sql("SELECT * FROM workspace_email").query().listOfRows());
    }

    private void assertNothingElseChanged(Snapshot before) {
        assertThat(snapshot()).isEqualTo(before);
        assertThat(publishedEvents).isEmpty();
        verify(firstAdminCreator, never()).createFirstAdmin(any(), any());
        verifyNoInteractions(signInProvisioner);
    }

    private record Snapshot(List<Map<String, Object>> workspaces, List<Map<String, Object>> emails) {}
}
