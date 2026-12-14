package vn.tsolve.triage.service.impl;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriUtils;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistDetail.Source;
import vn.tsolve.triage.dto.IssueAssistDetail.TimelineEntry;
import vn.tsolve.triage.dto.PanelDetail;
import vn.tsolve.triage.entity.SuggestionResultRecord;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository;
import vn.tsolve.triage.service.IssueAssistPanel;
import vn.tsolve.triage.service.IssueAssistService;

@Service
public class IssueAssistPanelImpl implements IssueAssistPanel {

    private final IssueAssistService issueAssist;
    private final SuggestionResultRecordRepository results;

    public IssueAssistPanelImpl(IssueAssistService issueAssist, SuggestionResultRecordRepository results) {
        this.issueAssist = issueAssist;
        this.results = results;
    }

    // The web detail decides who sees the issue and which sources they may open (AC-012.2), so the panel and the
    // Issue Assist screen never disagree.
    @Override
    @Transactional(readOnly = true)
    public Optional<PanelDetail> detail(String issueKey, TSolveUser user) {
        IssueAssistDetail detail;
        try {
            detail = issueAssist.detail(user, issueKey);
        } catch (NotFoundException hidden) {
            return Optional.empty();
        }
        SuggestionResultRecord row = results.findByJiraIssueKey(issueKey).orElseThrow();
        UUID best = row.getBestTicketId();
        boolean openable = best != null && detail.sources().stream().anyMatch(source -> isTicket(source, best));
        return Optional.of(new PanelDetail(
                detail.timeline().stream()
                        .filter(entry -> "COMMENTED".equals(entry.type()))
                        .map(TimelineEntry::at)
                        .findFirst()
                        .orElse(null),
                row.getJiraCommentId(),
                detail.summary().confidence(),
                openable ? best : null,
                "ASKED_BEFORE".equals(detail.summary().complexReason())));
    }

    @Override
    public String detailPath(String issueKey) {
        return "/issue-assist/" + UriUtils.encodePathSegment(issueKey, StandardCharsets.UTF_8);
    }

    private static boolean isTicket(Source source, UUID id) {
        return "TICKET".equals(source.type()) && id.toString().equals(source.id());
    }
}
