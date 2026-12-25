package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.review.repository.ProjectMembershipRepository;
import vn.tsolve.review.repository.ProjectMembershipRepository.ProjectRow;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;

class ProjectMembershipReviewAccessTest {

    private final ProjectMembershipRepository memberships = mock(ProjectMembershipRepository.class);
    private final ProjectMembershipReviewAccess access = new ProjectMembershipReviewAccess(memberships);

    private record Row(UUID publicId, UUID legacyId, String projectKey, UUID departmentId, boolean managed)
            implements ProjectRow {
        @Override
        public UUID getPublicId() {
            return publicId;
        }

        @Override
        public UUID getLegacyId() {
            return legacyId;
        }

        @Override
        public String getProjectKey() {
            return projectKey;
        }

        @Override
        public UUID getDepartmentId() {
            return departmentId;
        }

        @Override
        public boolean getManaged() {
            return managed;
        }
    }

    @Test
    void managedProjectIdsReturnsPublicAndLegacyIdsOfManagedProjectsOnly() {
        UUID accountId = UUID.randomUUID();
        UUID managedPublic = UUID.randomUUID();
        UUID managedLegacy = UUID.randomUUID();
        UUID otherPublic = UUID.randomUUID();
        UUID otherLegacy = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        when(memberships.isActiveAccount(accountId)).thenReturn(true);
        when(memberships.activeProjects(accountId))
                .thenReturn(List.of(
                        new Row(managedPublic, managedLegacy, "OPS", dept, true),
                        new Row(otherPublic, otherLegacy, "IT", dept, false)));

        assertThat(access.managedProjectIds(accountId)).contains(Set.of(managedPublic, managedLegacy));
    }

    @Test
    void readableProjectsMapsEveryActiveProjectByPublicAndLegacyId() {
        UUID accountId = UUID.randomUUID();
        UUID p1Public = UUID.randomUUID();
        UUID p1Legacy = UUID.randomUUID();
        UUID p2Public = UUID.randomUUID();
        UUID p2Legacy = UUID.randomUUID();
        UUID dept1 = UUID.randomUUID();
        UUID dept2 = UUID.randomUUID();
        when(memberships.isActiveAccount(accountId)).thenReturn(true);
        when(memberships.activeProjects(accountId))
                .thenReturn(List.of(
                        new Row(p1Public, p1Legacy, "OPS", dept1, true),
                        new Row(p2Public, p2Legacy, "IT", dept2, false)));

        var firstAccess = new ProjectAccess(new Project(p1Public, "OPS"), dept1, true);
        var secondAccess = new ProjectAccess(new Project(p2Public, "IT"), dept2, false);
        assertThat(access.readableProjects(accountId))
                .contains(Map.of(
                        p1Public, firstAccess,
                        p1Legacy, firstAccess,
                        p2Public, secondAccess,
                        p2Legacy, secondAccess));
    }

    @Test
    void returnsEmptyWithoutQueryingRepositoryWhenAccountIdIsNull() {
        assertThat(access.managedProjectIds(null)).isEmpty();
        verifyNoInteractions(memberships);
    }

    @Test
    void returnsEmptyWithoutLoadingProjectsWhenAccountIsInactive() {
        UUID accountId = UUID.randomUUID();
        when(memberships.isActiveAccount(accountId)).thenReturn(false);

        assertThat(access.readableProjects(accountId)).isEmpty();
        verify(memberships, never()).activeProjects(any());
    }
}
