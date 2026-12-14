package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistDetail.Permissions;
import vn.tsolve.triage.dto.IssueAssistDetail.Source;
import vn.tsolve.triage.dto.IssueAssistDetail.TimelineEntry;
import vn.tsolve.triage.dto.IssueAssistSummary;
import vn.tsolve.triage.dto.PanelDetail;
import vn.tsolve.triage.dto.SuggestionProject;
import vn.tsolve.triage.entity.SuggestionResultRecord;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository;
import vn.tsolve.triage.service.IssueAssistService;

/** The Issue Assist service for the Jira App, part 1 of KAN-554 (triage AC-012.1 to AC-012.3). */
class IssueAssistPanelImplTest {

    private static final String KEY = "SAM1-11";
    private static final UUID BEST = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final Instant COMMENTED_AT = Instant.parse("2026-12-14T02:12:00Z");
    private static final TSolveUser USER =
            new TSolveUser(UUID.randomUUID(), "an@acme.test", "An", Set.of(Role.TICKET_RESOLVER));

    private IssueAssistService issueAssist;
    private SuggestionResultRecordRepository results;
    private IssueAssistPanelImpl panel;

    @BeforeEach
    void setUp() {
        issueAssist = mock(IssueAssistService.class);
        results = mock(SuggestionResultRecordRepository.class);
        panel = new IssueAssistPanelImpl(issueAssist, results);
    }

    @Test
    void givesNothingWhenTheAccountMayNotSeeTheIssue_AC_012_2() {
        when(issueAssist.detail(USER, KEY)).thenThrow(new NotFoundException("MSG04", Map.of()));

        assertThat(panel.detail(KEY, USER)).isEmpty();
    }

    @Test
    void givesTheCommentTimeCommentIdOpenableBestTicketAndAskedFirst_AC_012_1_AC_012_3() {
        given(
                "ASKED_BEFORE",
                List.of(entry("ANSWERED"), entry("COMMENTED")),
                List.of(
                        new Source("WIKI", BEST.toString(), "A wiki page", null),
                        new Source("TICKET", UUID.randomUUID().toString(), "Other", null),
                        new Source("TICKET", BEST.toString(), "Best", null)));
        record(BEST, "10042");

        assertThat(panel.detail(KEY, USER))
                .contains(new PanelDetail(COMMENTED_AT, "10042", new BigDecimal("0.876"), BEST, true));
        assertThat(panel.detailPath("SAM 1/2")).isEqualTo("/issue-assist/SAM%201%2F2");
    }

    @Test
    void leavesOutTheCommentAndTicketWhenThereAreNone_AC_012_1() {
        given(null, List.of(), List.of());
        record(null, null);

        assertThat(panel.detail(KEY, USER)).contains(new PanelDetail(null, null, new BigDecimal("0.876"), null, false));
    }

    @Test
    void hidesABestTicketTheAccountMayNotOpen_AC_012_2() {
        given(
                "BELOW_THRESHOLD",
                List.of(),
                List.of(new Source("TICKET", UUID.randomUUID().toString(), "Other", null)));
        record(BEST, "10042");

        assertThat(panel.detail(KEY, USER))
                .get()
                .extracting(PanelDetail::bestTicketId)
                .isNull();
    }

    private void given(String complexReason, List<TimelineEntry> timeline, List<Source> sources) {
        var summary = new IssueAssistSummary(
                KEY,
                null,
                new SuggestionProject(UUID.randomUUID().toString(), "SAM1"),
                Instant.EPOCH,
                "COMPLEX",
                complexReason,
                new BigDecimal("0.876"),
                null,
                null,
                null);
        when(issueAssist.detail(USER, KEY))
                .thenReturn(new IssueAssistDetail(
                        summary, "Reply", sources, 0, null, List.of(), timeline, new Permissions(false, false)));
    }

    private void record(UUID bestTicketId, String commentId) {
        SuggestionResultRecord row = mock(SuggestionResultRecord.class);
        when(row.getBestTicketId()).thenReturn(bestTicketId);
        when(row.getJiraCommentId()).thenReturn(commentId);
        when(results.findByJiraIssueKey(KEY)).thenReturn(Optional.of(row));
    }

    private static TimelineEntry entry(String type) {
        return new TimelineEntry(type, COMMENTED_AT, null, null);
    }
}
