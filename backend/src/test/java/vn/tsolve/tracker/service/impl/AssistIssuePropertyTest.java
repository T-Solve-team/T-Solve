package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;

/** The {@code commented} key of {@code tsolve.assist} (TR2, AC-016.1, AC-016.3). */
class AssistIssuePropertyTest {

    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final Instant AT = Instant.parse("2026-12-14T09:00:00Z");

    private final TicketTrackerClient jira = mock(TicketTrackerClient.class);
    private final AssistIssueProperty property = new AssistIssueProperty(jira);

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "                                    | false | {\"commented\":\"2026-12-14T09:00:00Z\"}",
                "\"text\"                            | false | {\"commented\":\"2026-12-14T09:00:00Z\"}",
                "{\"reminded\":\"2026-12-14T08:00:00Z\"} | false"
                        + " | {\"reminded\":\"2026-12-14T08:00:00Z\",\"commented\":\"2026-12-14T09:00:00Z\"}",
                "{\"commented\":\"2026-12-13T09:00:00Z\"} | true | {\"commented\":\"2026-12-14T09:00:00Z\"}"
            })
    void readsCommentedAndMergesItKeepingOtherKeys_AC_016_1_AC_016_3(String stored, boolean commented, String written)
            throws Exception {
        ObjectMapper json = new ObjectMapper();
        Optional<JsonNode> existing = stored == null ? Optional.empty() : Optional.of(json.readTree(stored));
        given(jira.issueProperty(ACCOUNT, "ITSUP-1", AssistIssueProperty.PROPERTY_KEY))
                .willReturn(existing);

        AssistIssueProperty.State state = property.read(ACCOUNT, "ITSUP-1");
        property.writeCommented(ACCOUNT, "ITSUP-1", state.raw(), AT);

        assertThat(state.commented()).isEqualTo(commented);
        verify(jira).setIssueProperty(ACCOUNT, "ITSUP-1", AssistIssueProperty.PROPERTY_KEY, json.readTree(written));
    }
}
