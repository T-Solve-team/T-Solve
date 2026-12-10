package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;

class GapPortsTest {
    private final UserListService userListService = mock(UserListService.class);

    @Test
    void returnsEmptyAssigneeSearchWhenNoBeanRegistered_AC_004_4() {
        GapPorts ports = emptyPorts();

        assertThat(ports.searchAssignees("alice", 20)).isEmpty();
    }

    @Test
    void delegatesAssigneeSearchWhenBeanRegistered_AC_004_4() {
        KnowledgeGapAssignees assignees = mock(KnowledgeGapAssignees.class);
        AssigneeOption option = new AssigneeOption(UUID.randomUUID(), "Alice Nguyen", "alice@example.test");
        when(assignees.search("alice", 20)).thenReturn(List.of(option));
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, assignees),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, null),
                userListService);

        assertThat(ports.searchAssignees("alice", 20)).containsExactly(option);
        verify(assignees).search("alice", 20);
    }

    @Test
    void rejectsAssigneeEligibilityWhenNoBeanRegistered_AC_004_6() {
        GapPorts ports = emptyPorts();

        assertThat(ports.isEligibleAssignee(UUID.randomUUID())).isFalse();
    }

    @Test
    void delegatesAssigneeEligibilityWhenBeanRegistered_AC_004_6() {
        KnowledgeGapAssignees assignees = mock(KnowledgeGapAssignees.class);
        UUID eligibleId = UUID.randomUUID();
        UUID ineligibleId = UUID.randomUUID();
        when(assignees.isEligible(eligibleId)).thenReturn(true);
        when(assignees.isEligible(ineligibleId)).thenReturn(false);
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, assignees),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, null),
                userListService);

        assertThat(ports.isEligibleAssignee(eligibleId)).isTrue();
        assertThat(ports.isEligibleAssignee(ineligibleId)).isFalse();
    }

    @Test
    void returnsEmptySolutionLinkWhenNoBeanRegistered_AC_005_3() {
        GapPorts ports = emptyPorts();

        assertThat(ports.solution(UUID.randomUUID(), UUID.randomUUID())).isEmpty();
    }

    @Test
    void delegatesSolutionLinkWhenBeanRegistered_AC_005_1() {
        GapSolutionLinks solutionLinks = mock(GapSolutionLinks.class);
        UUID accountId = UUID.randomUUID();
        UUID solutionId = UUID.randomUUID();
        when(solutionLinks.solution(accountId, solutionId)).thenReturn(Optional.of("Reset SSO token"));
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, solutionLinks),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, null),
                userListService);

        assertThat(ports.solution(accountId, solutionId)).contains("Reset SSO token");
    }

    @Test
    void returnsEmptyWikiLinkWhenNoBeanRegistered_AC_005_3() {
        GapPorts ports = emptyPorts();

        assertThat(ports.wikiPage(UUID.randomUUID(), UUID.randomUUID())).isEmpty();
    }

    @Test
    void delegatesWikiLinkWhenBeanRegistered_AC_005_1() {
        GapWikiLinks wikiLinks = mock(GapWikiLinks.class);
        UUID accountId = UUID.randomUUID();
        UUID pageId = UUID.randomUUID();
        when(wikiLinks.wikiPage(accountId, pageId)).thenReturn(Optional.of("VPN setup guide"));
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, wikiLinks),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, null),
                userListService);

        assertThat(ports.wikiPage(accountId, pageId)).contains("VPN setup guide");
    }

    @Test
    void defaultsWorkspaceZoneToHoChiMinhWhenNoBeanRegistered_AC_003_6() {
        GapPorts ports = emptyPorts();

        assertThat(ports.workspaceZone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    @Test
    void delegatesWorkspaceZoneWhenBeanRegistered_AC_003_6() {
        GapWorkspaceZone zone = () -> ZoneId.of("UTC");
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, zone),
                provider(GapDepartmentNames.class, null),
                userListService);

        assertThat(ports.workspaceZone()).isEqualTo(ZoneId.of("UTC"));
    }

    @Test
    void fallsBackToActiveIdentityDepartmentsWhenNoBeanRegistered_AC_003_1() {
        UUID supportId = UUID.randomUUID();
        UUID platformId = UUID.randomUUID();
        UUID deletedId = UUID.randomUUID();
        var support = new DepartmentRefResponse(supportId, "Support");
        var platform = new DepartmentRefResponse(platformId, "Platform");
        when(userListService.departments()).thenReturn(List.of(support, platform));
        GapPorts ports = emptyPorts();

        assertThat(ports.departmentNames(Set.of(supportId, deletedId)))
                .containsExactlyEntriesOf(Map.of(supportId, "Support"));
        assertThat(ports.departmentNames(Set.of())).isEmpty();
        assertThat(ports.departmentNames(null)).isEmpty();
    }

    @Test
    void delegatesDepartmentNamesWhenBeanRegistered_AC_003_1() {
        UUID supportId = UUID.randomUUID();
        UUID deletedId = UUID.randomUUID();
        GapDepartmentNames departmentNames = mock(GapDepartmentNames.class);
        Set<UUID> requested = Set.of(supportId, deletedId);
        Map<UUID, String> expected = Map.of(supportId, "Support", deletedId, "Archived Ops");
        when(departmentNames.names(requested)).thenReturn(expected);
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, departmentNames),
                userListService);

        assertThat(ports.departmentNames(requested)).isEqualTo(expected);
        verifyNoInteractions(userListService);
    }

    private GapPorts emptyPorts() {
        return new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, null),
                userListService);
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        var factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
