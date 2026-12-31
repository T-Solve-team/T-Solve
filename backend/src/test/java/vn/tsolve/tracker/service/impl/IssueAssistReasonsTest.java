package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Reason codes map to fixed sentences and never echo unknown input (Issue Assist). */
class IssueAssistReasonsTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "NULL",
            value = {
                "NULL | The action could not be completed in Jira.",
                "'  ' | The action could not be completed in Jira.",
                "SOMETHING_ELSE | The action could not be completed in Jira.",
                "Secret Jira body for user@acme.test | The action could not be completed in Jira.",
                "CLOSE_REFUSED_secret | Closing for no response failed: Jira refused the transition.",
                "NO_DONE_TRANSITION | Closing for no response failed: the workflow has no transition to Done.",
                "SEVERAL_DONE_TRANSITIONS | Closing for no response failed: the workflow has more than one way to"
                        + " Done.",
                "DONE_NEEDS_FIELD | Closing for no response failed: the change to Done has a required field.",
                "DONE_MEANS_CANCELLED | Closing for no response failed: the only way to Done means cancelled.",
                "SOLVED_SEVERAL_DONE_TRANSITIONS | Closing after the Reporter's Solved failed: the workflow has more"
                        + " than one way to Done.",
                "SOLVED_DONE_NEEDS_FIELD | Closing after the Reporter's Solved failed: the change to Done has a"
                        + " required field.",
                "SOLVED_DONE_MEANS_CANCELLED | Closing after the Reporter's Solved failed: the only way to Done means"
                        + " cancelled.",
                "CLOSE_UNAVAILABLE | Closing for no response failed: Jira was unavailable after retries.",
                "CLOSE_REFUSED | Closing for no response failed: Jira refused the transition.",
                "SOLVED_NO_DONE_TRANSITION | Closing after the Reporter's Solved failed: the workflow has no"
                        + " transition to Done.",
                "SOLVED_CLOSE_REFUSED | Closing after the Reporter's Solved failed: Jira refused the transition.",
                "JIRA_NOT_CONNECTED | Action failed: the workspace has no connected Jira account.",
                "JIRA_READ_REFUSED | Action failed: Jira refused to read the issue.",
                "RESOLVER_NOT_LINKED | Could not assign the issue in Jira: the selected Resolver has no linked Jira"
                        + " account.",
                "ASSIGNEE_REFUSED | Could not assign the issue in Jira: Jira refused the assignee change.",
                "NO_DEFAULT_RESOLVER | No Resolver is assigned yet: assign it in Jira",
                "NO_RESOLVER | Hand-over failed: the project has no Resolver assigned.",
                "ASSIGNEE_NOT_IN_TSOLVE | The current Jira assignee is not linked to a T-Solve account.",
                "DUPLICATE_LINK_TYPE_MISSING | Linking the duplicate failed: the Duplicate link type does not exist on"
                        + " the Jira site.",
                "JIRA_REFUSED | Action failed: Jira refused the request.",
                "JIRA_UNAVAILABLE | Action failed: Jira was temporarily unavailable.",
                "CLOSE_REFUSED_403 | Closing for no response failed: Jira refused the transition (HTTP 403).",
                "CLOSE_REFUSED_40x | Closing for no response failed: Jira refused the transition.",
                "CLOSE_REFUSED_4030 | Closing for no response failed: Jira refused the transition.",
                "JIRA_REFUSED_409 | Action failed: Jira refused the request (HTTP 409).",
                "JIRA_REFUSED_abc | Action failed: Jira refused the request.",
                "ASSIGNEE_REFUSED_400 | Could not assign the issue in Jira: Jira refused the assignee change (HTTP"
                        + " 400).",
                "ASSIGNEE_REFUSED_4 | Could not assign the issue in Jira: Jira refused the assignee change."
            })
    void mapsEveryReasonCodeToItsFixedSentenceAndNeverEchoesUnknownInput_AC_021_5_AC_021_7(String code, String text) {
        assertThat(IssueAssistReasons.text(code)).isEqualTo(text);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "SOLVED_SEVERAL_DONE_TRANSITIONS | the workflow has more than one way to Done.",
                "SOLVED_DONE_NEEDS_FIELD | the change to Done has a required field.",
                "SOLVED_DONE_MEANS_CANCELLED | the only way to Done means cancelled.",
                "SOLVED_CLOSE_REFUSED | Jira refused the change.",
                "JIRA_NOT_CONNECTED | T-Solve is not connected to Jira."
            })
    void tellsThePersonInChargeToCloseTheIssueAndWhy_AC_017_8(String code, String why) {
        assertThat(IssueAssistReasons.closingNote(code))
                .isEqualTo("The reporter confirmed that this issue is solved. Please close it in Jira."
                        + " T-Solve did not close it: " + why);
    }
}
