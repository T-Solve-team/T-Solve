package vn.tsolve.wiki;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;

/** AC-009.31: changesets 098 and 099 on a company database that already holds synchronised pages. */
class WikiConfluenceFoldersMigrationIT {
    private static final String CHANGESET = "098-wiki-confluence-folders";

    @Test
    void keepsLinkedSpacesWithAllPagesExceptThoseMarkedNotAtSource_AC_009_31() throws Exception {
        var dataSource = TwoTenantDatabases.emptyDatabase("wiki_confluence_folders");
        var jdbc = new JdbcTemplate(dataSource);
        try (var connection = dataSource.getConnection();
                var liquibase = new Liquibase(
                        "db/changelog/db.changelog-master.xml",
                        new ClassLoaderResourceAccessor(),
                        new JdbcConnection(connection))) {
            int before = 0;
            for (var change : liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression())) {
                if (change.getId().equals(CHANGESET)) break;
                before++;
            }
            liquibase.update(before, new Contexts(), new LabelExpression());
            long department = jdbc.queryForObject(
                    "INSERT INTO department(name) VALUES ('Support') RETURNING department_id", Long.class);
            long space = jdbc.queryForObject(
                    "INSERT INTO space(department_id, name) VALUES (?, 'Wiki') RETURNING space_id",
                    Long.class,
                    department);
            jdbc.update("INSERT INTO app_user(email, full_name, status, created_at)"
                    + " VALUES ('km@acme.test', 'Manager', 'ACTIVE', now())");
            page(jdbc, space, "Kept", false);
            page(jdbc, space, "Gone", true);
            jdbc.update("""
                    INSERT INTO wiki_confluence_link(space_id, space_key, account_email, api_token_encrypted, linked_by,
                        linked_at, created_at, updated_at)
                    SELECT ?, 'SUP', 'bot@acme.test', 'v1:x', id, now(), now(), now() FROM app_user
                    """, space);

            liquibase.update(new Contexts(), new LabelExpression());
        }

        assertThat(jdbc.queryForList("SELECT title FROM wiki_document", String.class))
                .containsExactly("Kept");
        assertThat(jdbc.queryForMap(
                        "SELECT default_selected, CAST(page_marks AS text) AS marks FROM wiki_confluence_link"))
                .containsEntry("default_selected", true)
                .containsEntry("marks", "{}");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_chunk", Integer.class))
                .isEqualTo(1);
    }

    private static void page(JdbcTemplate jdbc, long space, String title, boolean notAtSource) {
        UUID id = jdbc.queryForObject("""
                INSERT INTO wiki_document(space_id, title, visibility, document_type, status, content, word_count,
                    index_status, source, source_page_id, source_url, not_at_source, created_at, updated_at)
                VALUES (?, ?, 'DEPARTMENT', 'OTHER', 'PUBLISHED', 'Body', 1, 'INDEXED', 'CONFLUENCE', ?,
                    'https://site.example/wiki/x', ?, now(), now())
                RETURNING wiki_document_id
                """, UUID.class, space, title, title, notAtSource);
        jdbc.update("""
                INSERT INTO wiki_chunk(wiki_document_id, position, text, embedding, model, created_at)
                VALUES (?, 0, 'Passage', array_fill(0.1, ARRAY[1024])::vector, 'bge-m3', now())
                """, id);
    }
}
