package vn.tsolve.ai.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import vn.tsolve.ai.client.ChatMessage;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.ai.dto.BatchDraft;
import vn.tsolve.ai.dto.BatchDraft.Status;
import vn.tsolve.ai.dto.IssueContent;
import vn.tsolve.ai.dto.ScanResult;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.ai.service.BatchProgress;
import vn.tsolve.ai.service.SensitiveDataScanner;
import vn.tsolve.ai.service.SimilarSolutions;
import vn.tsolve.ai.service.SolutionAiService;

class DraftBatchTest {

    private static final List<IssueContent> ISSUES = List.of(
            new IssueContent("First issue", "First description", List.of()),
            new IssueContent("Second issue", "Second description", List.of()),
            new IssueContent("Third issue", "Third description", List.of()));
    private static final ScanResult SCAN = new ScanResult(List.of(), true);
    private static final BatchDraft FAILED = new BatchDraft(Status.FAILED, null, null);
    private static final BatchDraft NOT_RUN = new BatchDraft(Status.NOT_RUN, null, null);

    private final LlmClient llm = mock(LlmClient.class);
    private final SensitiveDataScanner scanner = mock(SensitiveDataScanner.class);
    private final SolutionAiService service = new SolutionAiServiceImpl(
            llm,
            new ObjectMapper(),
            new StaticListableBeanFactory().getBeanProvider(SimilarSolutions.class),
            scanner,
            "0.9");

    @Test
    void AC_009_1_draftsInInputOrderOnTheCallerThread() {
        Thread caller = Thread.currentThread();
        AtomicInteger calls = new AtomicInteger();
        when(llm.chatInBatch(any(), any())).thenAnswer(invocation -> {
            int position = calls.getAndIncrement();
            List<ChatMessage> messages = invocation.getArgument(0);
            String summary = ISSUES.get(position).summary();
            assertThat(Thread.currentThread()).isSameAs(caller);
            assertThat(messages.getLast().content()).contains("<summary>" + summary + "</summary>");
            return answer(summary);
        });
        when(scanner.scanInBatch(any())).thenReturn(SCAN);

        List<BatchDraft> results = service.draftBatch(ISSUES, (position, done, total, draft) -> {
            assertThat(calls.get()).isEqualTo(done);
            return true;
        });

        assertThat(calls.get()).isEqualTo(3);
        assertThat(results).containsExactly(drafted("First issue"), drafted("Second issue"), drafted("Third issue"));
    }

    @Test
    void AC_009_2_returnsDraftedSectionsWithTheirScan() {
        when(llm.chatInBatch(any(), any())).thenReturn(answer("Drafted symptoms"));
        SolutionSections sections = drafted("Drafted symptoms").sections();
        when(scanner.scanInBatch(sections)).thenReturn(SCAN);

        assertThat(service.draftBatch(ISSUES.subList(0, 1), (position, done, total, draft) -> true))
                .containsExactly(new BatchDraft(Status.DRAFTED, sections, SCAN));
        verify(scanner).scanInBatch(sections);
    }

    @Test
    void AC_009_3_dropsTheFallbackForRowTwoAndDraftsRowThree() {
        when(llm.chatInBatch(any(), any())).thenReturn(answer("First"), "invalid JSON", answer("Third"));
        when(scanner.scanInBatch(any())).thenReturn(SCAN);
        BatchProgress progress = mock(BatchProgress.class);
        when(progress.onIssueDone(anyInt(), anyInt(), anyInt(), any())).thenReturn(true);

        assertThat(service.draftBatch(ISSUES, progress)).containsExactly(drafted("First"), FAILED, drafted("Third"));
        verify(scanner, times(2)).scanInBatch(any());
        verify(progress).onIssueDone(0, 1, 3, drafted("First"));
        verify(progress).onIssueDone(1, 2, 3, FAILED);
        verify(progress).onIssueDone(2, 3, 3, drafted("Third"));
    }

    @Test
    void AC_009_4_reportsEachScannedResultBeforeStartingTheNextIssue() {
        BatchDraft first = drafted("First");
        BatchDraft second = drafted("Second");
        when(llm.chatInBatch(any(), any())).thenReturn(answer("First"), answer("Second"));
        when(scanner.scanInBatch(any())).thenReturn(SCAN);
        BatchProgress progress = mock(BatchProgress.class);
        when(progress.onIssueDone(0, 1, 2, first)).thenReturn(true);
        when(progress.onIssueDone(1, 2, 2, second)).thenReturn(true);

        assertThat(service.draftBatch(ISSUES.subList(0, 2), progress)).containsExactly(first, second);

        var order = inOrder(llm, scanner, progress);
        order.verify(llm).chatInBatch(any(), any());
        order.verify(scanner).scanInBatch(first.sections());
        order.verify(progress).onIssueDone(0, 1, 2, first);
        order.verify(llm).chatInBatch(any(), any());
        order.verify(scanner).scanInBatch(second.sections());
        order.verify(progress).onIssueDone(1, 2, 2, second);
        order.verifyNoMoreInteractions();
    }

    @Test
    void AC_009_5_marksRemainingIssuesNotRunWhenProgressStopsAfterRowOne() {
        when(llm.chatInBatch(any(), any())).thenReturn(answer("First"));
        when(scanner.scanInBatch(any())).thenReturn(SCAN);
        BatchProgress stop = mock(BatchProgress.class);

        assertThat(service.draftBatch(ISSUES, stop)).containsExactly(drafted("First"), NOT_RUN, NOT_RUN);

        verify(llm).chatInBatch(any(), any());
        verify(scanner).scanInBatch(any());
        verify(stop).onIssueDone(0, 1, 3, drafted("First"));
        verifyNoMoreInteractions(stop);
    }

    @Test
    void AC_009_8_usesOnlyTheCallsThatWaitLongerForASlot() {
        when(llm.chatInBatch(any(), any())).thenReturn(answer("First"));
        when(scanner.scanInBatch(any())).thenReturn(SCAN);

        service.draftBatch(ISSUES.subList(0, 1), (position, done, total, draft) -> true);

        verify(llm, never()).chat(any(), any());
        verify(scanner, never()).scan(any());
    }

    @Test
    void AC_009_6_returnsEmptyWithoutContactingCollaborators() {
        BatchProgress progress = mock(BatchProgress.class);

        assertThat(service.draftBatch(List.of(), progress)).isEmpty();
        verifyNoInteractions(llm, scanner, progress);
    }

    @Test
    void AC_009_6_rejectsNullIssuesWithoutContactingCollaborators() {
        BatchProgress progress = mock(BatchProgress.class);

        assertThatThrownBy(() -> service.draftBatch(null, progress)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(llm, scanner, progress);
    }

    @Test
    void AC_009_7_returnsFailedForEveryIssueWhenTheLlmThrows() {
        when(llm.chatInBatch(any(), any())).thenThrow(new AiUnavailableException());

        assertThat(service.draftBatch(ISSUES, (position, done, total, draft) -> true))
                .containsExactly(FAILED, FAILED, FAILED);
        verify(llm, times(3)).chatInBatch(any(), any());
        verifyNoInteractions(scanner);
    }

    @Test
    void AC_009_7_propagatesProgressExceptionsAndStopsTheBatch() {
        when(llm.chatInBatch(any(), any())).thenReturn(answer("First"));
        when(scanner.scanInBatch(any())).thenReturn(SCAN);
        var failure = new IllegalStateException("Could not save result");

        assertThatThrownBy(() -> service.draftBatch(ISSUES, (position, done, total, draft) -> {
                    throw failure;
                }))
                .isSameAs(failure);
        verify(llm).chatInBatch(any(), any());
        verify(scanner).scanInBatch(any());
    }

    private static BatchDraft drafted(String symptoms) {
        return new BatchDraft(Status.DRAFTED, new SolutionSections(symptoms, "", "", "", ""), SCAN);
    }

    private static String answer(String symptoms) {
        return """
                {"symptoms":"%s","rootCause":"","resolutionSteps":"","workaround":"","scopeOfApplicability":""}
                """.formatted(symptoms);
    }
}
