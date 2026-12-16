package vn.tsolve.triage.service.impl;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriUtils;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistDetail.Source;
import vn.tsolve.triage.dto.IssueAssistDetail.TimelineEntry;
import vn.tsolve.triage.dto.PanelDetail;
import vn.tsolve.triage.entity.SuggestionResultRecord;
import vn.tsolve.triage.service.IssueAssistPanel;

@Service
public class IssueAssistPanelImpl implements IssueAssistPanel {

    private final IssueAssistLookup issueAssist;

    IssueAssistPanelImpl(IssueAssistLookup issueAssist) {
        this.issueAssist = issueAssist;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PanelDetail> detail(String issueKey, TSolveUser user) {
        return issueAssist
                .findVisibleDetail(user, issueKey)
                .map(visible -> panelDetail(visible.detail(), visible.row()));
    }

    private static PanelDetail panelDetail(IssueAssistDetail detail, SuggestionResultRecord row) {
        UUID best = row.getBestTicketId();
        boolean openable = best != null && detail.sources().stream().anyMatch(source -> isTicket(source, best));
        return new PanelDetail(
                detail.timeline().stream()
                        .filter(entry -> "COMMENTED".equals(entry.type()))
                        .map(TimelineEntry::at)
                        .findFirst()
                        .orElse(null),
                row.getJiraCommentId(),
                detail.summary().confidence(),
                openable ? best : null,
                row.isAskedBefore());
    }

    @Override
    public String detailPath(String issueKey) {
        return "/issue-assist/" + UriUtils.encodePathSegment(issueKey, StandardCharsets.UTF_8);
    }

    private static boolean isTicket(Source source, UUID id) {
        return "TICKET".equals(source.type()) && id.toString().equals(source.id());
    }
}
