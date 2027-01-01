package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;

/** The "needs action" marks of the Sign-up list (STORY-004). The timeout is 10 minutes. */
class SignupReviewIT extends SignupReviewTestSupport {

    @Test
    void marksCreationStuckOnlyAfterTheTimeout_AC_004_11_E25() throws Exception {
        UUID onTime = seed("ontime", "PENDING_APPROVAL", 2400);
        provisioningSince(onTime, 600);
        UUID late = seed("late", "PENDING_APPROVAL", 1800);
        provisioningSince(late, 601);

        JsonNode content = list("OPEN", 0, 20).path("content");

        assertNoMark(row(content, "ontime"));
        JsonNode stuck = row(content, "late");
        assertMark(stuck, "CREATION_STUCK");
        assertThat(stuck.path("actedAt").asText())
                .isEqualTo(NOW.minusSeconds(601).toString());
        for (UUID signup : List.of(onTime, late)) {
            assertThat(row(signup)).containsEntry("status", "PROVISIONING").containsEntry("version", 1);
        }
    }

    @Test
    void marksAPendingSignupWhoseApprovalFailed_AC_004_12() throws Exception {
        UUID lost = seed("lost", "PENDING_APPROVAL", 1800);
        provisioningSince(lost, 601);
        job.reconcile();
        when(provisioning.create(anyString(), anyString(), anyString(), anyString(), any()))
                .thenThrow(new WorkspaceCreationFailedException(3, new IllegalStateException()));
        approve(id, ACTOR, 0).andExpect(status().isBadGateway());
        seed("fresh", "PENDING_APPROVAL", 900);

        JsonNode content = list("OPEN", 0, 20).path("content");

        assertFailed(row(content, "acme"), "3");
        assertFailed(row(content, "lost"), "timeout");
        JsonNode fresh = row(content, "fresh");
        assertNoMark(fresh);
        assertThat(fresh.has("failureStep")).as("failureStep is present").isTrue();
        assertThat(fresh.path("failureStep").isNull()).isTrue();
    }

    @Test
    void marksARefusedFieldWithStepZero_AC_004_12_AC_004_6() throws Exception {
        when(provisioning.create(anyString(), anyString(), anyString(), anyString(), any()))
                .thenThrow(new WorkspaceRuleException(
                        "MSG155", "email", "The email belongs to another Workspace (GBR-16)."));
        approve(id, ACTOR, 0).andExpect(status().isBadGateway());

        assertFailed(row(list("OPEN", 0, 20).path("content"), "acme"), "0");
    }

    @Test
    void anEarlierFailureIsNoMarkWhileApprovedAgain_AC_004_12_edge_1() throws Exception {
        UUID again = seed("again", "PENDING_APPROVAL", 2400);
        provisioningSince(again, 60);
        UUID late = seed("late", "PENDING_APPROVAL", 1800);
        provisioningSince(late, 601);
        db.update("UPDATE workspace_signup SET failure_step='3' WHERE status='PROVISIONING'");

        JsonNode content = list("OPEN", 0, 20).path("content");

        assertNoMark(row(content, "again"));
        assertMark(row(content, "late"), "CREATION_STUCK");
    }

    @Test
    void listsMarkedSignupsFirstThenOldest_AC_004_1() throws Exception {
        seed("plain", "PENDING_APPROVAL", 7200);
        provisioningSince(seed("stuck-old", "PENDING_APPROVAL", 2400), 601);
        failed(seed("failed", "PENDING_APPROVAL", 1800));
        provisioningSince(seed("stuck-new", "PENDING_APPROVAL", 1200), 601);
        provisioningSince(seed("busy", "PENDING_APPROVAL", 900), 60);

        List<String> sites = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode body = list("OPEN", page, 2);
            assertThat(body.path("page").path("totalElements").asInt()).isEqualTo(6);
            body.path("content").forEach(row -> sites.add(row.path("siteName").asText()));
        }

        assertThat(sites).containsExactly("stuck-old", "failed", "stuck-new", "plain", "acme", "busy");
    }

    @Test
    void rejectedOrApprovedSignupsCarryNoMark_AC_004_12() throws Exception {
        UUID rejected = seed("rejected", "REJECTED", 2400);
        failed(rejected);
        UUID approved = seed("approved", "APPROVED", 1800);
        db.update(
                "UPDATE workspace_signup SET acted_by=?, acted_at=? WHERE workspace_signup_id=?",
                ACTOR,
                Timestamp.from(NOW.minusSeconds(601)),
                approved);

        JsonNode content = list("HISTORY", 0, 20).path("content");

        assertThat(content.findValuesAsText("siteName")).containsExactly("approved", "rejected");
        content.forEach(SignupReviewIT::assertNoMark);
    }

    private void failed(UUID signup) {
        db.update("UPDATE workspace_signup SET failure_step='3' WHERE workspace_signup_id=?", signup);
    }

    private JsonNode list(String view, int page, int size) throws Exception {
        return mapper.readTree(mvc.perform(get(PATH)
                        .with(operator(ACTOR))
                        .param("view", view)
                        .param("page", String.valueOf(page))
                        .param("size", String.valueOf(size)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    }

    private static JsonNode row(JsonNode content, String site) {
        for (JsonNode row : content) {
            if (row.path("siteName").asText().equals(site)) {
                return row;
            }
        }
        throw new AssertionError("No row for " + site + " in " + content);
    }

    private static void assertMark(JsonNode row, String mark) {
        assertThat(row.has("needsAction")).as("needsAction is present").isTrue();
        assertThat(row.path("needsAction").asText()).isEqualTo(mark);
    }

    private static void assertNoMark(JsonNode row) {
        assertThat(row.has("needsAction")).as("needsAction is present").isTrue();
        assertThat(row.path("needsAction").isNull())
                .as("needsAction of %s", row)
                .isTrue();
    }

    private static void assertFailed(JsonNode row, String step) {
        assertThat(row.path("status").asText()).isEqualTo("PENDING_APPROVAL");
        assertMark(row, "APPROVAL_FAILED");
        assertThat(row.path("failureStep").asText()).isEqualTo(step);
    }
}
