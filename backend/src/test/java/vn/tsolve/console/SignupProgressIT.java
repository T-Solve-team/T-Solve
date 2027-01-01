package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Timestamp;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.console.config.ConsoleRestClients;
import vn.tsolve.console.controller.ConsoleOverviewController;
import vn.tsolve.console.service.impl.ConsoleOverviewServiceImpl;
import vn.tsolve.console.service.impl.WorkspaceLoadServiceImpl;
import vn.tsolve.identity.service.WorkspaceAccountReader;

/** What the Console reads about a creation: the running step, the attempts and the poll interval (STORY-013). */
@Import({
    ConsoleOverviewController.class,
    ConsoleOverviewServiceImpl.class,
    WorkspaceLoadServiceImpl.class,
    ConsoleRestClients.class
})
@TestPropertySource(
        properties = "GRAFANA_TENANT_DASHBOARD_URL=https://grafana.example.test/d/tenant-load?var-workspace={siteName}")
class SignupProgressIT extends SignupReviewTestSupport {

    private static final String LOG_PAGE = "https://grafana.example.test/d/tsolve-provisioning-log";
    private static final int RETENTION_SECONDS = 15 * 24 * 60 * 60;
    private static final String OTHER_OPERATOR = "second@tsolve.io.vn";
    private static final String SITE_URL = "https://acme.example.test";

    @MockBean
    WorkspaceAccountReader accounts;

    @ParameterizedTest
    @ValueSource(ints = {0, 3, 7})
    void listCarriesTheRunningStep_AC_013_1(int running) throws Exception {
        provisioningSince(id, 60);
        UUID older = attempt(id, "FAILED", "TIMEOUT", 1000);
        step(older, 0, "RUNNING", 1000);
        UUID latest = attempt(id, "RUNNING", null, 60);
        for (int done = 0; done < running; done++) step(latest, done, "DONE", 60 - done);
        step(latest, running, "RUNNING", 60 - running);

        JsonNode row = onlyRow("OPEN");

        assertThat(row.has("currentStep")).as("currentStep is present").isTrue();
        assertThat(row.get("currentStep").isInt()).isTrue();
        assertThat(row.get("currentStep").intValue()).isEqualTo(running);
    }

    @ParameterizedTest
    @CsvSource({"timedOut,OPEN", "noAttempt,OPEN", "betweenSteps,OPEN", "approved,HISTORY", "rejected,HISTORY"})
    void currentStepIsNullWhenNothingRuns_AC_013_1(String situation, String view) throws Exception {
        switch (situation) {
            case "timedOut" -> step(attempt(id, "FAILED", "TIMEOUT", 900), 2, "RUNNING", 900);
            case "noAttempt" -> provisioningSince(id, 60);
            case "betweenSteps" -> {
                provisioningSince(id, 60);
                UUID running = attempt(id, "RUNNING", null, 60);
                step(running, 0, "DONE", 60);
                step(running, 1, "DONE", 50);
            }
            case "approved" -> {
                setStatus("APPROVED");
                step(attempt(id, "SUCCEEDED", null, 900), 7, "RUNNING", 900);
            }
            default -> {
                setStatus("REJECTED");
                step(attempt(id, "FAILED", "UNEXPECTED", 900), 1, "FAILED", 900);
            }
        }

        assertNoCurrentStep(onlyRow(view));
    }

    @Test
    void oldAttemptGivesNoCurrentStep_edge_1() throws Exception {
        provisioningSince(id, 60);
        step(attempt(id, "FAILED", "TIMEOUT", 900), 2, "RUNNING", 900);

        assertNoCurrentStep(onlyRow("OPEN"));
    }

    @Test
    void latestRunningStepWins_edge_2() throws Exception {
        provisioningSince(id, 60);
        UUID running = attempt(id, "RUNNING", null, 60);
        step(running, 3, "RUNNING", 30);
        step(running, 2, "RUNNING", 40);

        assertThat(onlyRow("OPEN").path("currentStep").asText()).isEqualTo("3");
    }

    @Test
    void signupWithManyAttemptsIsListedOnce_edge_3() throws Exception {
        provisioningSince(id, 60);
        UUID older = attempt(id, "FAILED", "DATABASE_WRITE", 900);
        for (int done = 0; done < 3; done++) step(older, done, "DONE", 900 - done);
        UUID latest = attempt(id, "RUNNING", null, 60);
        for (int done = 0; done < 4; done++) step(latest, done, "DONE", 60 - done);
        step(latest, 4, "RUNNING", 40);
        step(latest, 5, "RUNNING", 30);

        mvc.perform(get(PATH).with(operator(ACTOR)).param("view", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].currentStep").value(5));
    }

    @Test
    void overviewCarriesThePollSeconds_AC_013_2() throws Exception {
        mvc.perform(get("/api/v1/console/overview").with(operator(ACTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.progressPollSeconds").value(3));
    }

    @Test
    void progressListsAttemptsNewestFirst_AC_013_6() throws Exception {
        provisioningSince(id, 100);
        UUID middle = attempt(id, "FAILED", "KEYCLOAK_NO_ANSWER", 2000);
        step(middle, 2, "FAILED", 1980);
        step(middle, 1, "DONE", 1990);
        step(middle, 0, "DONE", 2000);
        UUID newest = attempt(id, "RUNNING", null, 100);
        step(newest, 1, "RUNNING", 90);
        step(newest, 0, "DONE", 100);
        UUID oldest = attempt(id, "FAILED", "DATABASE_CREATE", 3000);
        db.update("UPDATE provisioning_attempt SET cleanup_needed=true WHERE attempt_id=?", oldest);
        step(oldest, 1, "FAILED", 2990);
        step(oldest, 0, "DONE", 3000);
        step(attempt(seed("other", "PROVISIONING", 500), "RUNNING", null, 50), 0, "RUNNING", 50);

        String expected = "{\"siteUrl\":null,\"logRetentionDays\":15,\"attempts\":["
                + attemptJson(
                        newest,
                        100,
                        "RUNNING",
                        null,
                        null,
                        false,
                        stepJson(newest, 0, "DONE", 100) + "," + stepJson(newest, 1, "RUNNING", 90))
                + ","
                + attemptJson(
                        middle,
                        2000,
                        "FAILED",
                        2,
                        "KEYCLOAK_NO_ANSWER",
                        false,
                        stepJson(middle, 0, "DONE", 2000)
                                + ","
                                + stepJson(middle, 1, "DONE", 1990)
                                + ","
                                + stepJson(middle, 2, "FAILED", 1980))
                + ","
                + attemptJson(
                        oldest,
                        3000,
                        "FAILED",
                        1,
                        "DATABASE_CREATE",
                        true,
                        stepJson(oldest, 0, "DONE", 3000) + "," + stepJson(oldest, 1, "FAILED", 2990))
                + "]}";

        progress(id, operator(ACTOR))
                .andExpect(status().isOk())
                .andExpect(content().json(expected, true));
    }

    @Test
    void progressIsEmptyForAnOldSignup_AC_013_6() throws Exception {
        progress(id, operator(ACTOR))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"attempts\":[],\"siteUrl\":null,\"logRetentionDays\":15}", true));
    }

    @Test
    void attemptAndStepCarryTheLogUrl_AC_013_11() throws Exception {
        UUID earlier = attempt(id, "FAILED", "DATABASE_CREATE", 3000);
        step(earlier, 0, "DONE", 3000);
        step(earlier, 1, "FAILED", 2990);
        UUID later = attempt(id, "SUCCEEDED", null, 900);
        step(later, 7, "DONE", 880);

        JsonNode attempts = progressBody().path("attempts");

        assertLogUrl(attempts.path(0), logUrl(later, 900, "now"));
        assertLogUrl(attempts.path(0).path("steps").path(0), logUrl(later, 880, millis(875 - 5)));
        assertLogUrl(attempts.path(1), logUrl(earlier, 3000, "now"));
        assertLogUrl(attempts.path(1).path("steps").path(0), logUrl(earlier, 3000, millis(2995 - 5)));
        assertLogUrl(attempts.path(1).path("steps").path(1), logUrl(earlier, 2990, millis(2985 - 5)));
    }

    @ParameterizedTest
    @CsvSource({"RUNNING,", "FAILED,TIMEOUT"})
    void unfinishedStepLogsRunToNow_edge_1(String result, String reason) throws Exception {
        UUID unfinished = attempt(id, result, reason, 900);
        step(unfinished, 2, "RUNNING", 890);

        JsonNode step = progressBody().path("attempts").path(0).path("steps").path(0);

        assertLogUrl(step, logUrl(unfinished, 890, "now"));
    }

    @ParameterizedTest
    @CsvSource({"0,false", "1,true"})
    void noUrlForAnOldAttempt_AC_013_12(int secondsOver, boolean expired) throws Exception {
        int age = RETENTION_SECONDS + secondsOver;
        UUID old = attempt(id, "FAILED", "UNEXPECTED", age);
        step(old, 0, "FAILED", age - 10);
        UUID recent = attempt(id, "SUCCEEDED", null, 900);
        step(recent, 7, "DONE", 880);

        JsonNode attempts = progressBody().path("attempts");
        JsonNode newer = attempts.path(0);
        JsonNode older = attempts.path(1);

        assertLogUrl(newer, logUrl(recent, 900, "now"));
        assertLogUrl(newer.path("steps").path(0), logUrl(recent, 880, millis(875 - 5)));
        assertThat(newer.path("logsExpired").asText()).isEqualTo("false");
        assertLogUrl(older, expired ? null : logUrl(old, age, "now"));
        assertLogUrl(older.path("steps").path(0), expired ? null : logUrl(old, age - 10, millis(age - 15 - 5)));
        assertThat(older.path("logsExpired").asText()).isEqualTo(String.valueOf(expired));
    }

    /** The link from 5 seconds before a start that was {@code age} seconds ago. */
    private static String logUrl(UUID attempt, int age, String to) {
        return LOG_PAGE + "?var-ref=" + attempt + "&from=" + millis(age + 5) + "&to=" + to;
    }

    /** The epoch milliseconds {@code age} seconds before NOW. */
    private static String millis(int age) {
        return String.valueOf(NOW.minusSeconds(age).toEpochMilli());
    }

    private static void assertLogUrl(JsonNode node, String expected) {
        assertThat(node.has("logUrl")).as("logUrl is present").isTrue();
        assertThat(node.get("logUrl").isNull() ? null : node.get("logUrl").asText())
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"APPROVED,SUCCEEDED,true", "APPROVED,,true", "REJECTED,FAILED,false", "PROVISIONING,RUNNING,false"})
    void progressCarriesTheSiteUrl_AC_013_5(String status, String result, boolean hasUrl) throws Exception {
        setStatus(status);
        if (result != null) attempt(id, result, "FAILED".equals(result) ? "UNEXPECTED" : null, 900);

        JsonNode body = progressBody();

        assertThat(body.has("siteUrl")).as("siteUrl is present").isTrue();
        assertThat(body.get("siteUrl").isNull() ? null : body.get("siteUrl").asText())
                .isEqualTo(hasUrl ? SITE_URL : null);
        assertThat(body.path("attempts")).hasSize(result == null ? 0 : 1);
    }

    @ParameterizedTest
    @CsvSource({
        "FAILED,UNEXPECTED,5,FAILED,5",
        "SUCCEEDED,,7,FAILED,",
        "FAILED,TIMEOUT,2,RUNNING,",
        "FAILED,UNEXPECTED,,,",
        "FAILED,TIMEOUT,1,FAILED,1"
    })
    void failedStepFollowsTheAttempt_edge_4(
            String result, String reason, Integer stepNumber, String stepResult, Integer expected) throws Exception {
        UUID recorded = attempt(id, result, reason, 900);
        if (stepNumber != null) step(recorded, stepNumber, stepResult, 890);

        JsonNode read = progressBody().path("attempts").path(0);

        assertThat(read.path("result").asText()).isEqualTo(result);
        assertThat(read.has("failedStep")).as("failedStep is present").isTrue();
        assertThat(
                        read.get("failedStep").isNull()
                                ? null
                                : read.get("failedStep").intValue())
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"email,MSG155,", "companyName,,The company name is not allowed."})
    void progressCarriesTheRefusal_AC_004_6(String field, String code, String rule) throws Exception {
        UUID refused = attempt(id, "FAILED", "REFUSED", 900);
        db.update(
                "UPDATE provisioning_attempt SET refused_field=?, refused_code=?, refused_rule=? WHERE attempt_id=?",
                field,
                code,
                rule,
                refused);

        progress(id, operator(ACTOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts[0].reasonCode").value("REFUSED"))
                .andExpect(jsonPath("$.attempts[0].refusedField").value(field))
                .andExpect(jsonPath("$.attempts[0].refusedCode").value(code))
                .andExpect(jsonPath("$.attempts[0].refusedRule").value(rule));
    }

    @Test
    void unknownSignupIs404_AC_013_6() throws Exception {
        progress(id, operator(ACTOR)).andExpect(status().isOk());

        progress(UUID.randomUUID(), operator(ACTOR))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    @WithTSolveUser
    void onlyAnOperatorReadsProgress_AC_011_1() throws Exception {
        progress(id, anonymous()).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH + "/{id}/progress", id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        mvc.perform(get(PATH + "/{id}/progress", id).with(operator(ACTOR)).header("Host", "admin.example.test"))
                .andExpect(status().isOk());
    }

    private ResultActions progress(UUID signup, RequestPostProcessor session) throws Exception {
        return mvc.perform(get(PATH + "/{id}/progress", signup).with(session));
    }

    private JsonNode progressBody() throws Exception {
        return mapper.readTree(progress(id, operator(ACTOR))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    }

    /** The one row of the view, read by an Operator who did not start the creation. */
    private JsonNode onlyRow(String view) throws Exception {
        JsonNode rows = mapper.readTree(
                        mvc.perform(get(PATH).with(operator(OTHER_OPERATOR)).param("view", view))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .path("content");
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private static void assertNoCurrentStep(JsonNode row) {
        assertThat(row.has("currentStep")).as("currentStep is present").isTrue();
        assertThat(row.get("currentStep").isNull()).isTrue();
    }

    private void setStatus(String status) {
        db.update("UPDATE workspace_signup SET status=? WHERE workspace_signup_id=?", status, id);
    }

    /** An attempt that started {@code age} seconds before NOW; a finished one ended 5 seconds later. */
    private UUID attempt(UUID signup, String result, String reason, int age) {
        UUID attempt = UUID.randomUUID();
        db.update("""
                INSERT INTO provisioning_attempt
                (attempt_id, workspace_signup_id, operator, started_at, ended_at, result, reason_code, cleanup_needed)
                VALUES (?, ?, ?, ?, ?, ?, ?, false)
                """, attempt, signup, ACTOR, at(age), "RUNNING".equals(result) ? null : at(age - 5), result, reason);
        return attempt;
    }

    /** A step that started {@code age} seconds before NOW; a finished one ended 5 seconds later. */
    private void step(UUID attempt, int step, String result, int age) {
        db.update(
                "INSERT INTO provisioning_attempt_step (attempt_id, step, started_at, ended_at, result) "
                        + "VALUES (?, ?, ?, ?, ?)",
                attempt,
                step,
                at(age),
                "RUNNING".equals(result) ? null : at(age - 5),
                result);
    }

    private static Timestamp at(int age) {
        return Timestamp.from(NOW.minusSeconds(age));
    }

    private static String attemptJson(
            UUID attempt,
            int age,
            String result,
            Integer failedStep,
            String reason,
            boolean cleanupNeeded,
            String steps) {
        return """
                {"referenceId":"%s","operator":"%s","startedAt":"%s","endedAt":%s,"result":"%s","failedStep":%s,
                 "reasonCode":%s,"refusedField":null,"refusedCode":null,"refusedRule":null,"cleanupNeeded":%s,
                 "logUrl":"%s","logsExpired":false,"steps":[%s]}
                """.formatted(
                        attempt,
                        ACTOR,
                        NOW.minusSeconds(age),
                        endedAt(result, age),
                        result,
                        failedStep,
                        reason == null ? "null" : "\"" + reason + "\"",
                        cleanupNeeded,
                        logUrl(attempt, age, "now"),
                        steps);
    }

    private static String stepJson(UUID attempt, int step, String result, int age) {
        String to = "RUNNING".equals(result) ? "now" : millis(age - 5 - 5);
        return "{\"step\":%d,\"result\":\"%s\",\"startedAt\":\"%s\",\"endedAt\":%s,\"logUrl\":\"%s\"}"
                .formatted(step, result, NOW.minusSeconds(age), endedAt(result, age), logUrl(attempt, age, to));
    }

    private static String endedAt(String result, int age) {
        return "RUNNING".equals(result) ? "null" : "\"" + NOW.minusSeconds(age - 5) + "\"";
    }
}
