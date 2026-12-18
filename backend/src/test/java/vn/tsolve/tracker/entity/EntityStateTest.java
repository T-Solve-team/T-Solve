package vn.tsolve.tracker.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.tracker.dto.AnswerKind;

/** Entity rules over state that only native updates fill in (the columns are not insertable). */
class EntityStateTest {

    private static final Instant NOW = Instant.parse("2026-12-14T02:00:00Z");

    @Test
    void suggestionResultKnowsWhenItHasASuggestionOrACommentAndATokenWhenItIsUnused_AC_011_4_AC_012_4_TR3() {
        SuggestionResult result = new SuggestionResult(UUID.randomUUID(), "ITSUP-1", "Summary", "Description", NOW);
        assertThat(result.hasSuggestion()).isFalse();
        assertThat(result.hasComment()).isFalse();
        assertThat(result.isAskedBefore()).isFalse();
        assertThat(new SuggestionResult(UUID.randomUUID(), "ITSUP-2", "S", "D", NOW, true).isAskedBefore())
                .isTrue();

        ReflectionTestUtils.setField(result, "suggestedSolution", "Restart the VPN.");
        ReflectionTestUtils.setField(result, "jiraCommentId", "10042");

        assertThat(result.hasSuggestion()).isTrue();
        assertThat(result.hasComment()).isTrue();

        // An answer token is unused until it is used or expired (TR3).
        IssueAnswerToken token = new IssueAnswerToken(UUID.randomUUID(), AnswerKind.SOLVED, "hash", NOW);
        assertThat(token.isUnused()).isTrue();

        ReflectionTestUtils.setField(token, "usedAt", NOW);
        assertThat(token.isUnused()).isFalse();

        ReflectionTestUtils.setField(token, "usedAt", null);
        ReflectionTestUtils.setField(token, "expiredAt", NOW);
        assertThat(token.isUnused()).isFalse();
    }
}
