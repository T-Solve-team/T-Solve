package vn.tsolve.tracker.service;

import java.util.UUID;
import vn.tsolve.tracker.dto.IssueTypeRef;

public interface IssueTypeSettings {

    /** Whether Issue Assist of the Project handles issues of this type (TR13, project-integration AC-022.10). */
    boolean supports(UUID projectId, IssueTypeRef type);
}
