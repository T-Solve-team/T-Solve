package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.entity.IssueAnswerToken;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.IssueAnswerTokenRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;

@ExtendWith(MockitoExtension.class)
class AnswerTokensTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final Instant NOW = Instant.parse("2026-12-14T09:00:00Z");

    @Mock
    private IssueAnswerTokenRepository tokens;

    @Mock
    private SuggestionResultRepository suggestions;

    @Test
    void issuesTwoTokensOf43CharactersAndStoresOnlyTheirHashes_AC_017_5_E113() {
        given(suggestions.findById(SUGGESTION_ID)).willReturn(Optional.of(mock(SuggestionResult.class)));

        AnswerTokens.Issued issued = answerTokens().issue(SUGGESTION_ID);

        assertThat(issued.solved()).hasSize(AnswerTokens.TOKEN_LENGTH).matches("[A-Za-z0-9_-]+");
        assertThat(issued.notSolved()).hasSize(AnswerTokens.TOKEN_LENGTH).isNotEqualTo(issued.solved());
        assertThat(issued.toString()).doesNotContain(issued.solved()).doesNotContain(issued.notSolved());
        ArgumentCaptor<IssueAnswerToken> saved = ArgumentCaptor.forClass(IssueAnswerToken.class);
        verify(tokens, times(2)).save(saved.capture());
        List<IssueAnswerToken> pair = saved.getAllValues();
        assertThat(pair)
                .extracting(IssueAnswerToken::getKind)
                .containsExactly(AnswerKind.SOLVED, AnswerKind.NOT_SOLVED);
        assertThat(pair)
                .extracting(IssueAnswerToken::getTokenHash)
                .containsExactly(AnswerTokens.hash(issued.solved()), AnswerTokens.hash(issued.notSolved()))
                .allSatisfy(hash -> assertThat(hash).hasSize(64).matches("[0-9a-f]+"))
                .doesNotContain(issued.solved(), issued.notSolved());
        assertThat(pair).allSatisfy(token -> assertThat(token.getSuggestionId()).isEqualTo(SUGGESTION_ID));
    }

    @Test
    void replacesAPairLeftByACrashedRunBeforeSaving_AC_016_3() {
        given(suggestions.findById(SUGGESTION_ID)).willReturn(Optional.of(mock(SuggestionResult.class)));

        answerTokens().issue(SUGGESTION_ID);

        InOrder order = inOrder(tokens);
        order.verify(tokens).deleteBySuggestion(SUGGESTION_ID);
        order.verify(tokens, times(2)).save(any());
    }

    @Test
    void neverReplacesTheTokensOfAPostedComment_AC_016_3() {
        SuggestionResult commented = mock(SuggestionResult.class);
        given(commented.hasComment()).willReturn(true);
        given(suggestions.findById(SUGGESTION_ID)).willReturn(Optional.of(commented));

        assertThatThrownBy(() -> answerTokens().issue(SUGGESTION_ID)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(tokens);
    }

    @Test
    void findsATokenByTheHashOfTheRawToken_AC_017_5() {
        String raw = "a".repeat(AnswerTokens.TOKEN_LENGTH);
        IssueAnswerToken stored = new IssueAnswerToken(SUGGESTION_ID, AnswerKind.SOLVED, AnswerTokens.hash(raw), NOW);
        given(tokens.findByTokenHash(AnswerTokens.hash(raw))).willReturn(Optional.of(stored));

        assertThat(answerTokens().find(raw)).contains(stored);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "short",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa+",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa%2F",
                "<script>alert(1)</script>"
            })
    void answersAMalformedTokenEmptyWithoutReadingTheDatabase_E115(String raw) {
        assertThat(answerTokens().find(raw)).isEmpty();
        verify(tokens, never()).findByTokenHash(anyString());
    }

    @Test
    void claimsOnceAndExpiresTheSibling_E109() {
        IssueAnswerToken token = mock(IssueAnswerToken.class);
        UUID tokenId = UUID.randomUUID();
        given(token.getId()).willReturn(tokenId);
        given(token.getSuggestionId()).willReturn(SUGGESTION_ID);
        given(tokens.claim(tokenId, NOW)).willReturn(1, 0);

        assertThat(answerTokens().claim(token, NOW)).isTrue();
        assertThat(answerTokens().claim(token, NOW)).isFalse();

        verify(tokens, times(1)).expireSiblings(SUGGESTION_ID, tokenId, NOW);
    }

    @Test
    void expiresEveryUnusedTokenOfASuggestion_TR3() {
        given(tokens.expireAllUnused(SUGGESTION_ID, NOW)).willReturn(2);

        assertThat(answerTokens().expireAll(SUGGESTION_ID, NOW)).isEqualTo(2);
    }

    private AnswerTokens answerTokens() {
        return new AnswerTokens(tokens, suggestions);
    }
}
