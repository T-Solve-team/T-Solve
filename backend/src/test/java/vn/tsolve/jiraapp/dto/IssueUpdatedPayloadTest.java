package vn.tsolve.jiraapp.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Assignee;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Changelog;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Fields;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Issue;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Item;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Status;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.StatusCategory;

/** Every part of a Forge event may be missing; what is missing reads as empty (jira-app AC-005.10). */
class IssueUpdatedPayloadTest {

    private static final Item STATUS = new Item("status", "3", "10002");
    private static final TextNode DESCRIPTION = TextNode.valueOf("Reconnect fails.");

    private static IssueUpdatedPayload withChangelog(Changelog changelog) {
        return new IssueUpdatedPayload("jira-mover", null, changelog);
    }

    private static IssueUpdatedPayload withFields(Fields fields) {
        return new IssueUpdatedPayload("jira-mover", new Issue("ITSUP-7", fields), null);
    }

    private static IssueUpdatedPayload withStatus(Status status) {
        return withFields(new Fields("VPN drops", null, status, null));
    }

    private static IssueUpdatedPayload withAssignee(String atlassianId, Assignee assignee) {
        return new IssueUpdatedPayload(
                atlassianId, new Issue("ITSUP-7", new Fields("VPN drops", null, null, assignee)), null);
    }

    static Stream<Arguments> statusChanges() {
        return Stream.of(
                Arguments.of(withChangelog(null), Optional.empty()),
                Arguments.of(withChangelog(new Changelog(null)), Optional.empty()),
                Arguments.of(withChangelog(new Changelog(List.of(new Item("assignee", "a", "b")))), Optional.empty()),
                Arguments.of(withChangelog(new Changelog(Arrays.asList(null, STATUS))), Optional.of(STATUS)));
    }

    @ParameterizedTest
    @MethodSource("statusChanges")
    void findsTheStatusItemOfTheChangelog_AC_005_10(IssueUpdatedPayload event, Optional<Item> expected) {
        assertThat(event.statusChange()).isEqualTo(expected);
    }

    static Stream<Arguments> statusCategories() {
        return Stream.of(
                Arguments.of(new IssueUpdatedPayload("jira-mover", null, null), Optional.empty()),
                Arguments.of(withStatus(null), Optional.empty()),
                Arguments.of(withStatus(new Status(null)), Optional.empty()),
                Arguments.of(withStatus(new Status(new StatusCategory(null))), Optional.empty()),
                Arguments.of(withStatus(new Status(new StatusCategory(" "))), Optional.empty()),
                Arguments.of(withStatus(new Status(new StatusCategory(" done "))), Optional.of("done")));
    }

    @ParameterizedTest
    @MethodSource("statusCategories")
    void readsTheStatusCategoryAfterTheChangeWhenTheEventCarriesIt_AC_005_10(
            IssueUpdatedPayload event, Optional<String> expected) {
        assertThat(event.statusCategory()).isEqualTo(expected);
    }

    static Stream<Arguments> draftOwners() {
        return Stream.of(
                Arguments.of(new IssueUpdatedPayload("jira-mover", null, null), Optional.of("jira-mover")),
                Arguments.of(withAssignee("jira-mover", null), Optional.of("jira-mover")),
                Arguments.of(withAssignee("jira-mover", new Assignee(" ")), Optional.of("jira-mover")),
                Arguments.of(withAssignee("jira-mover", new Assignee(" jira-assignee ")), Optional.of("jira-assignee")),
                Arguments.of(withAssignee(null, null), Optional.empty()),
                Arguments.of(withAssignee(" ", new Assignee(null)), Optional.empty()));
    }

    @ParameterizedTest
    @MethodSource("draftOwners")
    void ownsTheDraftByTheAssigneeElseTheMover_AC_005_7(IssueUpdatedPayload event, Optional<String> expected) {
        assertThat(event.draftOwner()).isEqualTo(expected);
    }

    static Stream<Arguments> texts() {
        return Stream.of(
                Arguments.of(new IssueUpdatedPayload("jira-mover", null, null), Optional.empty(), "", null),
                Arguments.of(
                        new IssueUpdatedPayload("jira-mover", new Issue(" ITSUP-7 ", null), null),
                        Optional.of("ITSUP-7"),
                        "",
                        null),
                Arguments.of(withFields(new Fields(null, null, null, null)), Optional.of("ITSUP-7"), "", null),
                Arguments.of(
                        withFields(new Fields("VPN drops", DESCRIPTION, null, null)),
                        Optional.of("ITSUP-7"),
                        "VPN drops",
                        DESCRIPTION));
    }

    @ParameterizedTest
    @MethodSource("texts")
    void readsTheIssueKeySummaryAndDescriptionOrNothingWhenMissing_AC_005_10(
            IssueUpdatedPayload event, Optional<String> issueKey, String summary, JsonNode description) {
        assertThat(event.issueKey()).isEqualTo(issueKey);
        assertThat(event.summary()).isEqualTo(summary);
        assertThat(event.description()).isEqualTo(description);
    }
}
