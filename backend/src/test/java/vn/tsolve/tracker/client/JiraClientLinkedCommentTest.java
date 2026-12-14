package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.CommentRun;
import vn.tsolve.tracker.dto.JiraAccount;

/** AC-016.1, AC-016.4: the answer links as ADF link marks, customer-visible on a service project. */
class JiraClientLinkedCommentTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String COMMENT_URL =
            "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/issue/ITSUP-1/comment";
    private static final List<List<CommentRun>> PARAGRAPHS = List.of(
            List.of(CommentRun.text("T-Solve suggestion:")),
            List.of(
                    CommentRun.link("Solved", "https://acme.tsolve.io.vn/answer/s"),
                    CommentRun.text(" · "),
                    CommentRun.link("Not solved", "https://acme.tsolve.io.vn/answer/n")));
    private static final String DOC = """
            {
              "type": "doc",
              "version": 1,
              "content": [
                {"type": "paragraph", "content": [{"type": "text", "text": "T-Solve suggestion:"}]},
                {"type": "paragraph", "content": [
                  {"type": "text", "text": "Solved",
                   "marks": [{"type": "link", "attrs": {"href": "https://acme.tsolve.io.vn/answer/s"}}]},
                  {"type": "text", "text": " · "},
                  {"type": "text", "text": "Not solved",
                   "marks": [{"type": "link", "attrs": {"href": "https://acme.tsolve.io.vn/answer/n"}}]}
                ]}
              ]
            }
            """;

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void postsTheLinksAsAdfLinkMarks_AC_016_1() {
        jira.expect(requestTo(COMMENT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"body\": " + DOC + "}", true))
                .andRespond(withSuccess("{\"id\": \"10042\"}", MediaType.APPLICATION_JSON));

        assertThat(client.addLinkedComment(ACCOUNT, "ITSUP-1", PARAGRAPHS, false))
                .isEqualTo("10042");
        jira.verify();
    }

    @Test
    void postsItCustomerVisibleOnAServiceProject_AC_016_4() {
        jira.expect(requestTo(COMMENT_URL))
                .andExpect(content()
                        .json(
                                "{\"body\": " + DOC
                                        + ", \"properties\": [{\"key\": \"sd.public.comment\","
                                        + " \"value\": {\"internal\": false}}]}",
                                true))
                .andRespond(withSuccess("{\"id\": \"10043\"}", MediaType.APPLICATION_JSON));

        assertThat(client.addLinkedComment(ACCOUNT, "ITSUP-1", PARAGRAPHS, true))
                .isEqualTo("10043");
        jira.verify();
    }
}
