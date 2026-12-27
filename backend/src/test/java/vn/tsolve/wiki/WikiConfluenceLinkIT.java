package vn.tsolve.wiki;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.wiki.dto.WikiConfluenceLink;
import vn.tsolve.wiki.repository.WikiPermissionRepository;

class WikiConfluenceLinkIT extends WikiReadTestSupport {
    @Test
    void settingsHoldNoLinkForAnUnlinkedSpace_AC_009_13() {
        assertThat(settings().getSettings(space).confluence()).isNull();
    }

    @Test
    void settingsHoldTheLinkWithTheLinkerAndLastSyncButNoToken_AC_009_13() {
        jdbc.update("""
                INSERT INTO wiki_confluence_link(space_id, space_key, account_email, api_token_encrypted, linked_by,
                    linked_at, last_sync_at, last_sync_result, last_sync_error_code, created_at, updated_at)
                VALUES (?, 'SUP', 'bot@acme.test', 'v1:secret', ?, '2026-12-17T01:00:00Z', '2026-12-17T02:00:00Z',
                    'FAILED', 'UNAUTHORIZED', now(), now())
                """, space, user);

        assertThat(settings().getSettings(space).confluence())
                .isEqualTo(new WikiConfluenceLink(
                        "SUP",
                        "bot@acme.test",
                        Instant.parse("2026-12-17T01:00:00Z"),
                        "Reader Name",
                        false,
                        Instant.parse("2026-12-17T02:00:00Z"),
                        "FAILED",
                        "UNAUTHORIZED"));
    }

    private WikiPermissionRepository settings() {
        return new WikiPermissionRepository(new NamedParameterJdbcTemplate(jdbc));
    }
}
