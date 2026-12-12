package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import vn.tsolve.triage.dto.ManagedProject;
import vn.tsolve.triage.dto.SuggestionAccuracy;
import vn.tsolve.triage.dto.SuggestionAccuracy.Point;
import vn.tsolve.triage.exception.ProjectNotManagedException;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository.AnsweredSuggestion;
import vn.tsolve.triage.service.ManagedProjects;

@ExtendWith(MockitoExtension.class)
class SuggestionAccuracyServiceImplTest {

    private static final String MANAGER = "00000000-0000-0000-0000-000000000001";
    private static final UUID PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final ManagedProject PROJECT = new ManagedProject(3L, PROJECT_ID.toString(), "SUPPORT");

    @Mock
    private SuggestionResultRecordRepository repository;

    @Mock
    private ManagedProjects managedProjects;

    @InjectMocks
    private SuggestionAccuracyServiceImpl service;

    @Test
    void AC_010_1_countsInclusiveThresholdsAndRoundsSolvedShare() {
        List<AnsweredSuggestion> rows = new ArrayList<>(Collections.nCopies(27, answered("0.49", "YES")));
        rows.add(answered("0.50", "YES"));
        rows.add(answered("0.55", "NO"));
        rows.add(answered("0.950", "YES"));
        givenEligibleRows(rows);

        SuggestionAccuracy result = service.getSuggestionAccuracy(MANAGER, PROJECT_ID);

        assertThat(result.enoughData()).isTrue();
        assertThat(result.points())
                .containsExactly(
                        point("0.50", 3, "0.667"),
                        point("0.55", 2, "0.500"),
                        point("0.60", 1, "1.000"),
                        point("0.65", 1, "1.000"),
                        point("0.70", 1, "1.000"),
                        point("0.75", 1, "1.000"),
                        point("0.80", 1, "1.000"),
                        point("0.85", 1, "1.000"),
                        point("0.90", 1, "1.000"),
                        point("0.95", 1, "1.000"));
    }

    @ParameterizedTest
    @CsvSource({"29, false, 0", "30, true, 10"})
    void AC_010_2_E25_requiresExactlyThirtyEligibleRows(int rows, boolean enoughData, int points) {
        givenEligibleRows(Collections.nCopies(rows, answered("0.95", "YES")));

        SuggestionAccuracy result = service.getSuggestionAccuracy(MANAGER, PROJECT_ID);

        assertThat(result.enoughData()).isEqualTo(enoughData);
        assertThat(result.points()).hasSize(points);
    }

    @Test
    void AC_010_3_refusesAnUnmanagedProjectBeforeReadingResults() {
        given(managedProjects.of(MANAGER))
                .willReturn(List.of(new ManagedProject(4L, "00000000-0000-0000-0000-000000000004", "OTHER")));

        assertThatThrownBy(() -> service.getSuggestionAccuracy(MANAGER, PROJECT_ID))
                .isInstanceOfSatisfying(ProjectNotManagedException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.getCode()).isEqualTo("MSG08");
                });
        verifyNoInteractions(repository);
    }

    @Test
    void AC_010_4_readsOnlyProjectRowsWithAnAnswerAndRecordedConfidence() {
        givenEligibleRows(Collections.nCopies(30, answered("0.95", "YES")));

        SuggestionAccuracy result = service.getSuggestionAccuracy(MANAGER, PROJECT_ID);

        verify(repository).findByProjectIdAndReporterAnswerIsNotNullAndConfidenceIsNotNull(PROJECT_ID);
        assertThat(result.points()).hasSize(10).allSatisfy(point -> assertThat(point.answered())
                .isEqualTo(30));
    }

    @Test
    void AC_010_1_E26_returnsNullShareWhenNoAnswerReachesTheThreshold() {
        givenEligibleRows(Collections.nCopies(30, answered("0.50", "NO")));

        SuggestionAccuracy result = service.getSuggestionAccuracy(MANAGER, PROJECT_ID);

        assertThat(result.enoughData()).isTrue();
        assertThat(result.points()).hasSize(10);
        assertThat(result.points().getFirst()).isEqualTo(point("0.50", 30, "0.000"));
        assertThat(result.points().subList(1, 10)).allSatisfy(point -> {
            assertThat(point.answered()).isZero();
            assertThat(point.solvedShare()).isNull();
        });
    }

    private void givenEligibleRows(List<AnsweredSuggestion> rows) {
        given(managedProjects.of(MANAGER)).willReturn(List.of(PROJECT));
        given(repository.findByProjectIdAndReporterAnswerIsNotNullAndConfidenceIsNotNull(PROJECT_ID))
                .willReturn(rows);
    }

    private static AnsweredSuggestion answered(String confidence, String answer) {
        return new AnsweredRow(new BigDecimal(confidence), answer);
    }

    private static Point point(String threshold, int answered, String share) {
        return new Point(new BigDecimal(threshold), answered, new BigDecimal(share));
    }

    private record AnsweredRow(BigDecimal getConfidence, String getReporterAnswer) implements AnsweredSuggestion {}
}
