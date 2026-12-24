package vn.tsolve.platform.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;

public interface WorkspaceCatalog { // STORY-004
    Optional<WorkspaceSummary> findById(UUID workspaceId);

    Optional<WorkspaceSummary> findBySiteName(String siteName);

    Optional<WorkspaceSummary> findByCloudId(String cloudId);

    List<WorkspaceSummary> findActive(); // the Active Workspaces at the moment of the call; AC-004.29

    /** Active and Suspended Workspaces ordered by lower(company name), then site name; reads the Registry only. */
    List<WorkspaceSummary> findAll(); // AC-004.30

    /** Active and Suspended, in order of creation; reads the Registry only and binds nothing. */
    List<UUID> findAllIdsOldestFirst(); // AC-004.31

    /** Both statuses are always keys, 0 when none; reads the Registry only. */
    Map<WorkspaceStatus, Long> countByStatus(); // AC-004.30

    /** Links the Jira site to the bound Workspace (AC-004.19 to AC-004.24). */
    WorkspaceSummary linkJiraSite(String siteUrl);

    /** The bound Workspace cannot take a link, or the site's tenant information is unreadable. */
    final class JiraSiteLinkRefusedException extends RuntimeException {}

    void claimEmail(String email); // bound Workspace; AC-004.25, AC-004.26
}
