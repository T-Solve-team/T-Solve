package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.ticket.dto.OpenDraft;
import vn.tsolve.ticket.service.SolutionDraftService;

class OwnOpenDraftsAdapterTest {

    private static final UUID USER = new UUID(24, 1);
    private final SolutionDraftService drafts = mock(SolutionDraftService.class);
    private final OwnOpenDraftsAdapter adapter = new OwnOpenDraftsAdapter(drafts);

    @Test
    void readsOnlyTheCallersOpenDraftKeys_AC_024_15_E140_E141() {
        given(drafts.findOpenDrafts(USER))
                .willReturn(List.of(
                        new OpenDraft(USER, "SUP-7", Instant.EPOCH),
                        new OpenDraft(USER, "SUP-7", Instant.EPOCH),
                        new OpenDraft(USER, "SUP-8", Instant.EPOCH)));

        assertThat(adapter.issueKeys(USER)).containsExactlyInAnyOrder("SUP-7", "SUP-8");
        verify(drafts).findOpenDrafts(USER);
        verifyNoMoreInteractions(drafts);
    }

    @Test
    void returnsNoKeysWhenTheCallerHasNoOpenDrafts_AC_024_15() {
        given(drafts.findOpenDrafts(USER)).willReturn(List.of());

        assertThat(adapter.issueKeys(USER)).isEmpty();
    }

    @Test
    void letsTheTrackerHandleAFailedDraftRead_AC_024_18_E143() {
        var failure = new IllegalStateException("Draft read failed");
        given(drafts.findOpenDrafts(USER)).willThrow(failure);

        assertThat(catchThrowableOfType(() -> adapter.issueKeys(USER), IllegalStateException.class))
                .isSameAs(failure);
    }
}
