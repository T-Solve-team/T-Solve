package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import vn.tsolve.triage.service.impl.IssueAssistLookup.VisibleDetail;

/** The Issue Assist service for the Jira App, part 1 of KAN-554 (triage AC-012.1 to AC-012.3). */
class IssueAssistPanelImplTest {

    private static final String KEY = "SAM1-11";
    private static final UUID BEST = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final Instant COMMENTED_AT = Instant.parse("2026-12-14T02:12:00Z");
    private static final TSolveUser USER =
            new TSolveUser(UUID.randomUUID(), "an@acme.test", "An", Set.of(Role.TICKET_RESOLVER));

    private IssueAssistLookup issueAssist;
    private SuggestionResultRecord row;
    private IssueAssistPanelImpl panel;

    @BeforeEach
    void setUp() {
        issueAssist = mock(IssueAssistLookup.class);
        row = mock(SuggestionResultRecord.class);
        panel = new IssueAssistPanelImpl(issueAssist);
    }

    @Test
    void givesNothingWhenTheAccountMayNotSeeTheIssue_AC_012_2() {
        when(issueAssist.findVisibleDetail(USER, KEY)).thenReturn(Optional.empty());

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
        when(row.getBestTicketId()).thenReturn(BEST);
        when(row.getJiraCommentId()).thenReturn("10042");
        when(row.isAskedBefore()).thenReturn(true);

        assertThat(panel.detail(KEY, USER))
                .contains(new PanelDetail(COMMENTED_AT, "10042", new BigDecimal("0.876"), BEST, true));
        assertThat(panel.detailPath("SAM 1/2")).isEqualTo("/issue-assist/SAM%201%2F2");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void AC_012_1_assistOffPreservesStoredAskedFirst_BUG_474(boolean askedBefore) {
        given("ASSIST_OFF", List.of(), List.of());
        when(row.isAskedBefore()).thenReturn(askedBefore);

        assertThat(panel.detail(KEY, USER).orElseThrow().askedFirst()).isEqualTo(askedBefore);
    }

    @Test
    void leavesOutTheCommentAndTicketWhenThereAreNone_AC_012_1() {
        given(null, List.of(), List.of());

        assertThat(panel.detail(KEY, USER)).contains(new PanelDetail(null, null, new BigDecimal("0.876"), null, false));
    }

    @Test
    void hidesABestTicketTheAccountMayNotOpen_AC_012_2() {
        given(
                "BELOW_THRESHOLD",
                List.of(),
                List.of(new Source("TICKET", UUID.randomUUID().toString(), "Other", null)));
        when(row.getBestTicketId()).thenReturn(BEST);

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
        var detail = new IssueAssistDetail(
                summary, "Reply", sources, 0, null, List.of(), timeline, new Permissions(false, false));
        when(issueAssist.findVisibleDetail(USER, KEY)).thenReturn(Optional.of(new VisibleDetail(detail, row)));
    }

    private static TimelineEntry entry(String type) {
        return new TimelineEntry(type, COMMENTED_AT, null, null);
    }
}
