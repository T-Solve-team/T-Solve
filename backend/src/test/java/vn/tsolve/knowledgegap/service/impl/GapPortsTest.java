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
    void failsClosedWithInlineDefaultsWhenNoPortBeanIsRegistered_AC_003_1_AC_003_6_AC_004_4_AC_004_6_AC_005_3() {
        UUID supportId = UUID.randomUUID();
        UUID platformId = UUID.randomUUID();
        UUID deletedId = UUID.randomUUID();
        UUID unnamedId = UUID.randomUUID();
        when(userListService.departments())
                .thenReturn(List.of(
                        new DepartmentRefResponse(supportId, "Support"),
                        new DepartmentRefResponse(platformId, "Platform"),
                        new DepartmentRefResponse(unnamedId, null)));
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, null),
                userListService);

        assertThat(ports.searchAssignees("alice", 20)).isEmpty();
        assertThat(ports.isEligibleAssignee(UUID.randomUUID())).isFalse();
        assertThat(ports.solution(UUID.randomUUID(), UUID.randomUUID())).isEmpty();
        assertThat(ports.wikiPage(UUID.randomUUID(), UUID.randomUUID())).isEmpty();
        assertThat(ports.workspaceZone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
        assertThat(ports.departmentNames(Set.of(supportId, deletedId, unnamedId)))
                .containsExactlyEntriesOf(Map.of(supportId, "Support"));
        assertThat(ports.departmentNames(Set.of())).isEmpty();
        assertThat(ports.departmentNames(null)).isEmpty();
    }

    @Test
    void delegatesToEveryPortBeanWhenRegistered_AC_003_1_AC_003_6_AC_004_4_AC_004_6_AC_005_1() {
        KnowledgeGapAssignees assignees = mock(KnowledgeGapAssignees.class);
        GapSolutionLinks solutionLinks = mock(GapSolutionLinks.class);
        GapWikiLinks wikiLinks = mock(GapWikiLinks.class);
        GapWorkspaceZone zone = () -> ZoneId.of("UTC");
        GapDepartmentNames departmentNames = mock(GapDepartmentNames.class);
        AssigneeOption option = new AssigneeOption(UUID.randomUUID(), "Alice Nguyen", "alice@example.test");
        UUID eligibleId = UUID.randomUUID();
        UUID ineligibleId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID solutionId = UUID.randomUUID();
        UUID pageId = UUID.randomUUID();
        UUID supportId = UUID.randomUUID();
        UUID deletedId = UUID.randomUUID();
        Set<UUID> requested = Set.of(supportId, deletedId);
        Map<UUID, String> expectedNames = Map.of(supportId, "Support", deletedId, "Archived Ops");
        when(assignees.search("alice", 20)).thenReturn(List.of(option));
        when(assignees.isEligible(eligibleId)).thenReturn(true);
        when(assignees.isEligible(ineligibleId)).thenReturn(false);
        when(solutionLinks.solution(accountId, solutionId)).thenReturn(Optional.of("Reset SSO token"));
        when(wikiLinks.wikiPage(accountId, pageId)).thenReturn(Optional.of("VPN setup guide"));
        when(departmentNames.names(requested)).thenReturn(expectedNames);
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, assignees),
                provider(GapSolutionLinks.class, solutionLinks),
                provider(GapWikiLinks.class, wikiLinks),
                provider(GapWorkspaceZone.class, zone),
                provider(GapDepartmentNames.class, departmentNames),
                userListService);

        assertThat(ports.searchAssignees("alice", 20)).containsExactly(option);
        verify(assignees).search("alice", 20);
        assertThat(ports.isEligibleAssignee(eligibleId)).isTrue();
        assertThat(ports.isEligibleAssignee(ineligibleId)).isFalse();
        assertThat(ports.solution(accountId, solutionId)).contains("Reset SSO token");
        assertThat(ports.wikiPage(accountId, pageId)).contains("VPN setup guide");
        assertThat(ports.workspaceZone()).isEqualTo(ZoneId.of("UTC"));
        assertThat(ports.departmentNames(requested)).isEqualTo(expectedNames);
        verifyNoInteractions(userListService);
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        var factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
