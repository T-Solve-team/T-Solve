package vn.tsolve.triage.service.impl;

import java.util.Optional;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.entity.SuggestionResultRecord;

/** Internal to the service layer so the panel can use the same row that passed the web visibility check. */
interface IssueAssistLookup {
    Optional<VisibleDetail> findVisibleDetail(TSolveUser user, String issueKey);

    record VisibleDetail(IssueAssistDetail detail, SuggestionResultRecord row) {}
}
