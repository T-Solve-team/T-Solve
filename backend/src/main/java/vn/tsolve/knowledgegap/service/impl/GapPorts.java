package vn.tsolve.knowledgegap.service.impl;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;

/**
 * Single access point for knowledge-gap's optional cross-module ports, applying fail-closed inline defaults when no
 * adapter bean is registered.
 */
@Component
public class GapPorts {
    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final ObjectProvider<KnowledgeGapAssignees> assignees;
    private final ObjectProvider<GapSolutionLinks> solutionLinks;
    private final ObjectProvider<GapWikiLinks> wikiLinks;
    private final ObjectProvider<GapWorkspaceZone> workspaceZone;
    private final ObjectProvider<GapDepartmentNames> departmentNames;
    private final UserListService userListService;

    public GapPorts(
            ObjectProvider<KnowledgeGapAssignees> assignees,
            ObjectProvider<GapSolutionLinks> solutionLinks,
            ObjectProvider<GapWikiLinks> wikiLinks,
            ObjectProvider<GapWorkspaceZone> workspaceZone,
            ObjectProvider<GapDepartmentNames> departmentNames,
            UserListService userListService) {
        this.assignees = assignees;
        this.solutionLinks = solutionLinks;
        this.wikiLinks = wikiLinks;
        this.workspaceZone = workspaceZone;
        this.departmentNames = departmentNames;
        this.userListService = userListService;
    }

    public List<AssigneeOption> searchAssignees(String q, int limit) {
        KnowledgeGapAssignees port = assignees.getIfAvailable();
        return port != null ? port.search(q, limit) : List.of();
    }

    public boolean isEligibleAssignee(UUID accountId) {
        KnowledgeGapAssignees port = assignees.getIfAvailable();
        return port != null && port.isEligible(accountId);
    }

    public Optional<String> solution(UUID accountId, UUID solutionId) {
        GapSolutionLinks port = solutionLinks.getIfAvailable();
        return port != null ? port.solution(accountId, solutionId) : Optional.empty();
    }

    public Optional<String> wikiPage(UUID accountId, UUID pageId) {
        GapWikiLinks port = wikiLinks.getIfAvailable();
        return port != null ? port.wikiPage(accountId, pageId) : Optional.empty();
    }

    public ZoneId workspaceZone() {
        GapWorkspaceZone port = workspaceZone.getIfAvailable();
        return port != null ? port.zone() : DEFAULT_ZONE;
    }

    public Map<UUID, String> departmentNames(Set<UUID> departmentIds) {
        if (departmentIds == null || departmentIds.isEmpty()) {
            return Map.of();
        }
        GapDepartmentNames port = departmentNames.getIfAvailable();
        if (port != null) {
            return port.names(departmentIds);
        }
        Map<UUID, String> names = new LinkedHashMap<>();
        for (DepartmentRefResponse department : userListService.departments()) {
            if (departmentIds.contains(department.departmentId()) && department.name() != null) {
                names.putIfAbsent(department.departmentId(), department.name());
            }
        }
        return Map.copyOf(names);
    }
}
