package vn.tsolve.triage.service;

import org.springframework.data.domain.Page;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistQuery;
import vn.tsolve.triage.dto.IssueAssistSummary;

public interface IssueAssistService {

    Page<IssueAssistSummary> list(TSolveUser user, IssueAssistQuery query);

    IssueAssistDetail detail(TSolveUser user, String issueKey);

    void decideDuplicate(TSolveUser user, String issueKey, IssueAssistDecision decision);
}
