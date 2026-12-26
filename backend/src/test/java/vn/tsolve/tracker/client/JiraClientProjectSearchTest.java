package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerProjectPage;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** STORY-015: one page of the projects the Jira App can see. */
class JiraClientProjectSearchTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "app-token");
    private static final String SEARCH = "https://api.atlassian.com/ex/jira/" + CLOUD_ID
            + "/rest/api/3/project/search?orderBy=key&startAt=50&maxResults=50";

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void readsOnePageWithBearerThroughTheGateway_AC_015_1_AC_015_5_BUG_666() {
        jira.expect(requestTo(SEARCH))
                .andExpect(header("Authorization", "Bearer app-token"))
                .andRespond(withSuccess("""
                        {"startAt": 50, "isLast": false,
                         "values": [{"key": "HR", "name": "People", "projectCategory": {"id": "42", "name": "Staff"}},
                                    {"key": "ITSUP", "name": "IT support"}]}
                        """, MediaType.APPLICATION_JSON));

        TrackerProjectPage page = client.searchProjects(ACCOUNT, 50);

        assertThat(page.projects())
                .containsExactly(
                        new TrackerProjectRef("HR", "People", "42", "Staff"),
                        new TrackerProjectRef("ITSUP", "IT support", null, null));
        assertThat(page.isLast()).isFalse();
        jira.verify();
    }

    @Test
    void treatsAProjectWithoutANameAsUnavailable_AC_015_4() {
        jira.expect(requestTo(SEARCH))
                .andRespond(withSuccess(
                        "{\"isLast\": true, \"values\": [{\"key\": \"HR\", \"name\": \" \"}]}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.searchProjects(ACCOUNT, 50)).isInstanceOf(JiraUnavailableException.class);
    }

    @Test
    void rejectsOnForbidden_AC_015_4() {
        jira.expect(requestTo(SEARCH)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.searchProjects(ACCOUNT, 50)).isInstanceOf(JiraRejectedException.class);
    }
}
