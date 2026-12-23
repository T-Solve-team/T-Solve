package vn.tsolve.wiki;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class WikiConfluenceSchemaIT extends WikiReadTestSupport {
    @Test
    void keepsExistingDocumentsAsUploadsWithNoMarks_AC_009_18() {
        var id = document(space, null, "Guide", "DEPARTMENT", "INDEXED", "Text");

        var row = jdbc.queryForMap(
                "SELECT source, source_page_id, not_at_source, access_unmapped FROM wiki_document"
                        + " WHERE wiki_document_id = ?",
                id);

        assertThat(row.get("source")).isEqualTo("UPLOAD");
        assertThat(row.get("source_page_id")).isNull();
        assertThat(row.get("not_at_source")).isEqualTo(false);
        assertThat(row.get("access_unmapped")).isEqualTo(false);
    }

    @Test
    void storesAConfluencePageWithNoOwnerOrFile_AC_009_7() {
        var id = confluencePage(space, "101");

        assertThat(jdbc.queryForObject("SELECT source FROM wiki_document WHERE wiki_document_id = ?", String.class, id))
                .isEqualTo("CONFLUENCE");
    }

    @Test
    void refusesAnUploadWithoutOwnerOrFile_AC_009_7() {
        assertThatThrownBy(() -> jdbc.update("""
                        INSERT INTO wiki_document(space_id, title, visibility, status, content, word_count,
                            index_status, created_at, updated_at)
                        VALUES (?, 'No file', 'DEPARTMENT', 'PUBLISHED', 'x', 1, 'PENDING', now(), now())
                        """, space)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void refusesASecondDocumentForTheSamePageInASpace_AC_009_8() {
        confluencePage(space, "101");
        var other = space(department("Operations"), "Other Wiki");

        confluencePage(other, "101");

        assertThatThrownBy(() -> confluencePage(space, "101")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void allowsOneLinkPerSpaceAndPerConfluenceSpace_AC_009_3() {
        var other = space(department("Operations"), "Other Wiki");
        link(space, "SUP");

        assertThatThrownBy(() -> link(space, "OPS")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> link(other, "SUP")).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject(
                        "SELECT sync_state FROM wiki_confluence_link WHERE space_id = ?", String.class, space))
                .isEqualTo("IDLE");
    }

    private UUID confluencePage(long spaceId, String pageId) {
        return jdbc.queryForObject("""
                INSERT INTO wiki_document(space_id, title, visibility, document_type, status, content, word_count,
                    index_status, source, source_page_id, source_url, source_modified_at, source_author,
                    created_at, updated_at)
                VALUES (?, 'Page', 'DEPARTMENT', 'OTHER', 'PUBLISHED', 'Body', 1, 'PENDING', 'CONFLUENCE', ?,
                    'https://site.example/wiki/x', now(), 'Author', now(), now())
                RETURNING wiki_document_id
                """, UUID.class, spaceId, pageId);
    }

    private void link(long spaceId, String key) {
        jdbc.update("""
                INSERT INTO wiki_confluence_link(space_id, space_key, account_email, api_token_encrypted,
                    linked_by, linked_at, created_at, updated_at)
                VALUES (?, ?, 'bot@example.test', 'v1:x', ?, now(), now(), now())
                """, spaceId, key, user);
    }
}
