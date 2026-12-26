package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.fasterxml.jackson.core.JsonGenerationException;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.tsolve.ticket.dto.IssueStatusChange;
import vn.tsolve.ticket.dto.OpenDraft;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.entity.JiraIssueDoneState;
import vn.tsolve.ticket.entity.SolutionDraft;
import vn.tsolve.ticket.repository.JiraIssueDoneStateRepository;
import vn.tsolve.ticket.repository.SolutionDraftRepository;

class SolutionDraftServiceImplTest {

    private static final UUID CREATOR = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000126");
    private static final String ISSUE = "ITSUP-12";
    private static final Instant NOW = Instant.parse("2026-11-11T03:00:00Z");

    private final SolutionDraftRepository drafts = mock(SolutionDraftRepository.class);
    private final JiraIssueDoneStateRepository doneStates = mock(JiraIssueDoneStateRepository.class);
    private final SolutionDraftServiceImpl service =
            new SolutionDraftServiceImpl(drafts, doneStates, new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void recordsDoneStateCreatesDraftIfAbsentAndReportsWhetherCreated_AC_005_7_AC_005_9_AC_005_11() {
        SolutionSections issueText = new SolutionSections("VPN drops\n\nAfter sleep", "", "", "", "");
        given(drafts.insertIfAbsent(eq(CREATOR), eq(PROJECT), eq(ISSUE), any(), eq(NOW)))
                .willReturn(1, 0);

        assertThat(service.recordIssueStatus(new IssueStatusChange(PROJECT, ISSUE, true, CREATOR, issueText)))
                .isTrue();
        assertThat(service.recordIssueStatus(new IssueStatusChange(PROJECT, ISSUE, true, CREATOR, issueText)))
                .isFalse();

        verify(doneStates, times(2)).record(PROJECT, ISSUE, true, NOW);
        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        verify(drafts, times(2)).insertIfAbsent(eq(CREATOR), eq(PROJECT), eq(ISSUE), content.capture(), eq(NOW));
        assertThat(content.getValue()).contains("\"symptoms\":\"VPN drops\\n\\nAfter sleep\"");
    }

    @Test
    void recordsOnlyTheStateWithoutADraftOwner_AC_005_9_AC_005_11() {
        assertThat(service.recordIssueStatus(new IssueStatusChange(PROJECT, ISSUE, false, null, null)))
                .isFalse();

        verify(doneStates).record(PROJECT, ISSUE, false, NOW);
        verify(drafts, never()).insertIfAbsent(any(), any(), any(), any(), any());
    }

    @Test
    void replacesTheDraftOnlyWhileUnsaved_AC_005_11_AC_005_12() {
        SolutionSections ai = new SolutionSections("", "Old client", "Update", "", "");
        given(drafts.replaceIfUnsaved(eq(CREATOR), eq(PROJECT), eq(ISSUE), any(), eq(NOW)))
                .willReturn(1, 0);

        assertThat(service.replaceUnsavedDraft(CREATOR, PROJECT, ISSUE, ai)).isTrue();
        assertThat(service.replaceUnsavedDraft(CREATOR, PROJECT, ISSUE, ai)).isFalse();
        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        verify(drafts, times(2)).replaceIfUnsaved(eq(CREATOR), eq(PROJECT), eq(ISSUE), content.capture(), eq(NOW));
        assertThat(content.getValue()).contains("\"rootCause\":\"Old client\"", "\"symptoms\":\"\"");
    }

    @Test
    void serializationFailureThrowsWithoutLeakingDraftContent() throws Exception {
        ObjectMapper broken = mock(ObjectMapper.class);
        given(broken.writeValueAsString(any()))
                .willThrow(new JsonGenerationException("secret-section-text", (JsonGenerator) null));
        SolutionDraftServiceImpl withBrokenJson =
                new SolutionDraftServiceImpl(drafts, doneStates, broken, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> withBrokenJson.replaceUnsavedDraft(
                        CREATOR, PROJECT, ISSUE, new SolutionSections("secret", "", "", "", "")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Draft content could not be written")
                .hasNoCause();
        verify(drafts, never()).replaceIfUnsaved(any(), any(), any(), any(), any());
    }

    @Test
    void deletesOnlyTheDraftOfThisCreatorAndIssue_AC_004_14() {
        service.delete(CREATOR, PROJECT, ISSUE);

        verify(drafts).deleteDraft(CREATOR, PROJECT, ISSUE);
        verifyNoMoreInteractions(drafts, doneStates);
    }

    @Test
    void storesAFirstDraftUnvalidated_AC_005_1() {
        given(drafts.findByCreatorIdAndProjectIdAndIssueKey(CREATOR, PROJECT, ISSUE))
                .willReturn(Optional.empty());
        SolutionSections unfinished = new SolutionSections("Drops", "", "", "", "");

        service.save(CREATOR, PROJECT, ISSUE, unfinished);

        ArgumentCaptor<SolutionDraft> saved = ArgumentCaptor.forClass(SolutionDraft.class);
        verify(drafts).save(saved.capture());
        assertThat(saved.getValue().getCreatorId()).isEqualTo(CREATOR);
        assertThat(saved.getValue().getContent()).isEqualTo(unfinished);
        assertThat(saved.getValue().getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void replacesTheOnlyDraftOfTheIssue_AC_005_1() {
        SolutionDraft existing =
                new SolutionDraft(CREATOR, PROJECT, ISSUE, new SolutionSections("Old", "", "", "", ""), Instant.EPOCH);
        given(drafts.findByCreatorIdAndProjectIdAndIssueKey(CREATOR, PROJECT, ISSUE))
                .willReturn(Optional.of(existing));
        SolutionSections newer = new SolutionSections("New", "Cause", "", "", "");

        service.save(CREATOR, PROJECT, ISSUE, newer);

        assertThat(existing.getContent()).isEqualTo(newer);
        assertThat(existing.getUpdatedAt()).isEqualTo(NOW);
        verify(drafts, never()).save(any());
    }

    @Test
    void returnsOnlyTheCreatorsOwnDraft_AC_005_3() {
        SolutionDraft mine =
                new SolutionDraft(CREATOR, PROJECT, ISSUE, new SolutionSections("Mine", "", "", "", ""), NOW);
        given(drafts.findByCreatorIdAndProjectIdAndIssueKey(CREATOR, PROJECT, ISSUE))
                .willReturn(Optional.of(mine));
        given(drafts.findByCreatorIdAndProjectIdAndIssueKey(OTHER, PROJECT, ISSUE))
                .willReturn(Optional.empty());

        assertThat(service.find(CREATOR, PROJECT, ISSUE)).contains(mine.getContent());
        assertThat(service.find(OTHER, PROJECT, ISSUE)).isEmpty();
    }

    @Test
    void readsIssueDoneStateAndOpenDrafts() {
        JiraIssueDoneState done = mock(JiraIssueDoneState.class);
        given(done.isDone()).willReturn(true);
        given(doneStates.findByProjectIdAndIssueKey(PROJECT, ISSUE)).willReturn(Optional.of(done));
        given(doneStates.findByProjectIdAndIssueKey(PROJECT, "MISSING")).willReturn(Optional.empty());
        OpenDraft open = new OpenDraft(CREATOR, ISSUE, NOW);
        given(drafts.findOpenDrafts()).willReturn(List.of(open));
        given(drafts.findOpenDrafts(CREATOR)).willReturn(List.of(open));

        assertThat(service.findIssueDone(PROJECT, ISSUE)).contains(true);
        assertThat(service.findIssueDone(PROJECT, "MISSING")).isEmpty();
        assertThat(service.findOpenDrafts()).containsExactly(open);
        assertThat(service.findOpenDrafts(CREATOR)).containsExactly(open);
    }
}
