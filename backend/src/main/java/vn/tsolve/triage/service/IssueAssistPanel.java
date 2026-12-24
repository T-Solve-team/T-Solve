package vn.tsolve.triage.service;

import java.util.Optional;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.PanelDetail;

/** The Issue Assist service for the Jira App (STORY-012), with the same checks as the web endpoints. */
public interface IssueAssistPanel {

    /** The result of the issue for this user, or empty when the user may not see it or it has none (AC-009.5). */
    Optional<PanelDetail> detail(String issueKey, TSolveUser user);

    /** Confirms or dismisses the Possible duplicate, refused as on the web (AC-009.7, AC-012.2). */
    void decideDuplicate(String issueKey, TSolveUser user, IssueAssistDecision decision);

    /** The path of the issue's Issue Assist detail on the Workspace site (AC-012.3). */
    String detailPath(String issueKey);
}
