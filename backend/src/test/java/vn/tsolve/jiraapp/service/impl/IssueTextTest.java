package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.tsolve.ticket.dto.SolutionSections;

class IssueTextTest {

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                "' VPN drops ', 'After sleep\n', 'VPN drops\n\nAfter sleep'",
                "VPN drops, NULL, VPN drops",
                "VPN drops, '  ', VPN drops",
                "NULL, After sleep, After sleep",
                "'  ', After sleep, After sleep"
            })
    void putsTheTextsThatAreNotBlankInSymptomsABlankLineApart_AC_002_1(
            String summary, String description, String expected) {
        assertThat(IssueText.sections(summary, description)).isEqualTo(new SolutionSections(expected, "", "", "", ""));
    }

    @Test
    void cutsAnIssueLongerThanTheSolutionLimit_AC_002_1() {
        SolutionSections sections = IssueText.sections("S", "😀".repeat(12_000));

        assertThat(sections.symptoms().codePointCount(0, sections.symptoms().length()))
                .isEqualTo(IssueText.MAX_SOLUTION_LENGTH);
    }
}
