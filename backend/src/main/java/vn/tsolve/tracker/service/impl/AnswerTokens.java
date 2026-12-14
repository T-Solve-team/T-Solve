package vn.tsolve.tracker.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.entity.IssueAnswerToken;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.IssueAnswerTokenRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;

/**
 * The two single-use answer tokens of an Automatic comment (TR3, AC-017.5): 32 random bytes each, base64url without
 * padding (43 characters); only their SHA-256 hex hash is stored. A raw token never goes into a log or an exception.
 */
@Component
class AnswerTokens {

    /** The raw tokens of one Issue, put in the Automatic comment's links and nowhere else. */
    record Issued(String solved, String notSolved) {

        @Override
        public String toString() {
            return "Issued[tokens hidden]";
        }
    }

    static final int TOKEN_LENGTH = 43;

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{" + TOKEN_LENGTH + "}");
    private static final int TOKEN_BYTES = 32;

    private final IssueAnswerTokenRepository tokens;
    private final SuggestionResultRepository suggestions;
    private final SecureRandom random = new SecureRandom();
    private final Clock clock = Clock.systemUTC();

    AnswerTokens(IssueAnswerTokenRepository tokens, SuggestionResultRepository suggestions) {
        this.tokens = tokens;
        this.suggestions = suggestions;
    }

    /**
     * Issues the Solved and Not solved tokens of a suggestion in one transaction. A pair left by a crashed earlier run
     * is replaced, but only while the Issue has no Automatic comment: posted links are never invalidated here.
     */
    @Transactional
    Issued issue(UUID suggestionId) {
        SuggestionResult row = suggestions
                .findById(suggestionId)
                .orElseThrow(() -> new IllegalStateException("Suggestion result gone: " + suggestionId));
        if (row.hasComment()) {
            throw new IllegalStateException("Answer tokens not replaced, comment already posted: " + suggestionId);
        }
        tokens.deleteBySuggestion(suggestionId);
        Instant now = clock.instant();
        String solved = newToken();
        String notSolved = newToken();
        tokens.save(new IssueAnswerToken(suggestionId, AnswerKind.SOLVED, hash(solved), now));
        tokens.save(new IssueAnswerToken(suggestionId, AnswerKind.NOT_SOLVED, hash(notSolved), now));
        tokens.flush();
        return new Issued(solved, notSolved);
    }

    /** The stored token of a raw token; a malformed one is answered empty without reading the database (E115). */
    Optional<IssueAnswerToken> find(String rawToken) {
        if (!isWellFormed(rawToken)) {
            return Optional.empty();
        }
        return tokens.findByTokenHash(hash(rawToken));
    }

    /**
     * Marks the token used and expires its sibling in one transaction; false when it was already used or expired, so
     * of two tabs at once only one claims (edge row 109).
     */
    @Transactional
    boolean claim(IssueAnswerToken token, Instant now) {
        if (tokens.claim(token.getId(), now) != 1) {
            return false;
        }
        tokens.expireSiblings(token.getSuggestionId(), token.getId(), now);
        return true;
    }

    /** Expires every unused token of a suggestion (TR3: the Issue closed). Returns how many expired. */
    @Transactional
    int expireAll(UUID suggestionId, Instant now) {
        return tokens.expireAllUnused(suggestionId, now);
    }

    static boolean isWellFormed(String rawToken) {
        return rawToken != null && TOKEN.matcher(rawToken).matches();
    }

    static String hash(String rawToken) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available");
        }
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
