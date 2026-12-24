package vn.tsolve.search.retrieval.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.search.embedding.repository.PgVector;
import vn.tsolve.search.retrieval.dto.RetrievedSolution;
import vn.tsolve.search.retrieval.dto.RetrievedTicketSolution;
import vn.tsolve.search.retrieval.dto.SimilarJiraTicket;
import vn.tsolve.search.retrieval.repository.SolutionRetrievalRepository;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;

class SolutionRetrievalImplTest {
    private final SolutionRetrievalRepository repository = mock(SolutionRetrievalRepository.class);
    private final SolutionRetrieval retrieval = new SolutionRetrievalImpl(repository);
    private static final UUID PROJECT = UUID.randomUUID();

    @ParameterizedTest
    @MethodSource("badArguments")
    void rejectsBadArgumentsBeforeQuerying_AC_010_5_AC_011_4(UUID project, float[] vector, double minimum, int size) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> retrieval.nearestInProjectDepartment(project, vector, minimum, size));
        if (project != null) {
            assertThatIllegalArgumentException().isThrownBy(() -> retrieval.nearest(vector, minimum, size));
        }
        verifyNoInteractions(repository);
    }

    private static Stream<Arguments> badArguments() {
        float[] nonFinite = vector();
        nonFinite[1] = Float.NaN;
        return Stream.of(
                Arguments.of(null, vector(), 0.7, 5),
                Arguments.of(PROJECT, null, 0.7, 5),
                Arguments.of(PROJECT, new float[0], 0.7, 5),
                Arguments.of(PROJECT, new float[1023], 0.7, 5),
                Arguments.of(PROJECT, new float[1025], 0.7, 5),
                Arguments.of(PROJECT, nonFinite, 0.7, 5),
                Arguments.of(PROJECT, vector(), -0.1, 5),
                Arguments.of(PROJECT, vector(), 1.1, 5),
                Arguments.of(PROJECT, vector(), Double.NaN, 5),
                Arguments.of(PROJECT, vector(), Double.POSITIVE_INFINITY, 5),
                Arguments.of(PROJECT, vector(), 0.7, 0));
    }

    @Test
    void returnsSectionsWithoutTicketDetailsAndTheSolutionScope_AC_010_2_AC_011_2() {
        UUID ticket = UUID.randomUUID();
        var row = mock(SolutionRetrievalRepository.TicketSolutionRow.class);
        when(row.getTicketId()).thenReturn(ticket);
        when(row.getSymptoms()).thenReturn("symptoms");
        when(row.getRootCause()).thenReturn("cause");
        when(row.getResolutionSteps()).thenReturn("steps");
        when(row.getWorkaround()).thenReturn("  \n ");
        when(row.getScopeOfApplicability()).thenReturn("scope");
        when(row.getStatus()).thenReturn("PUBLISHED");
        when(row.getSolutionScope()).thenReturn("PROJECT");
        when(row.getSimilarity()).thenReturn(0.9);
        when(repository.nearest(anyString(), anyDouble(), anyInt())).thenReturn(List.of(row));
        when(repository.nearestInProjectDepartment(any(UUID.class), anyString(), anyDouble(), anyInt()))
                .thenReturn(List.of(row));

        assertThat(retrieval.nearest(vector(), 0.7, 5))
                .containsExactly(
                        new RetrievedSolution(ticket, "symptoms", "cause", "steps", null, "scope", "PUBLISHED", 0.9));
        assertThat(retrieval.nearestInProjectDepartment(PROJECT, vector(), 0.7, 5))
                .containsExactly(new RetrievedTicketSolution(
                        ticket, "symptoms", "cause", "steps", null, "scope", "PROJECT", 0.9));
        when(row.getStatus()).thenReturn("NEEDS_UPDATE");
        assertThat(retrieval.nearest(vector(), 0.7, 5).getFirst().status()).isEqualTo("NEEDS_UPDATE");
        when(row.getWorkaround()).thenReturn("temporary fix");
        assertThat(retrieval.nearest(vector(), 0.7, 5).getFirst().workaround()).isEqualTo("temporary fix");
        assertThat(retrieval
                        .nearestInProjectDepartment(PROJECT, vector(), 0.7, 5)
                        .getFirst()
                        .workaround())
                .isEqualTo("temporary fix");
        when(row.getSymptoms()).thenReturn(" ");
        when(row.getScopeOfApplicability()).thenReturn(null);
        assertThat(retrieval.nearest(vector(), 0.7, 5).getFirst())
                .extracting(RetrievedSolution::symptoms, RetrievedSolution::scopeOfApplicability)
                .containsExactly(null, null);
        when(row.getSymptoms()).thenReturn("\t");
        when(row.getScopeOfApplicability()).thenReturn("");
        assertThat(retrieval
                        .nearestInProjectDepartment(PROJECT, vector(), 0.7, 5)
                        .getFirst())
                .extracting(RetrievedTicketSolution::symptoms, RetrievedTicketSolution::scopeOfApplicability)
                .containsExactly(null, null);
        assertThat(Arrays.stream(RetrievedSolution.class.getRecordComponents()).map(component -> component.getName()))
                .containsExactly(
                        "ticketId",
                        "symptoms",
                        "rootCause",
                        "resolutionSteps",
                        "workaround",
                        "scopeOfApplicability",
                        "status",
                        "similarity");
        assertThat(Arrays.stream(RetrievedTicketSolution.class.getRecordComponents())
                        .map(component -> component.getName()))
                .containsExactly(
                        "ticketId",
                        "symptoms",
                        "rootCause",
                        "resolutionSteps",
                        "workaround",
                        "scopeOfApplicability",
                        "solutionScope",
                        "similarity");
    }

    @Test
    void takesNoUserAndEmbedsNothing_AC_010_4_AC_011_5() throws Exception {
        when(repository.nearest(anyString(), anyDouble(), anyInt())).thenReturn(List.of());
        when(repository.nearestInProjectDepartment(any(UUID.class), anyString(), anyDouble(), anyInt()))
                .thenReturn(List.of());
        assertThat(retrieval.nearest(vector(), 0, 1)).isEmpty();
        verify(repository).nearest(PgVector.literal(vector()), 0, 1);
        assertThat(retrieval.nearestInProjectDepartment(PROJECT, vector(), 0, 1))
                .isEmpty();
        verify(repository).nearestInProjectDepartment(PROJECT, PgVector.literal(vector()), 0, 1);
        assertThat(SolutionRetrieval.class.getMethod("nearest", float[].class, double.class, int.class))
                .isNotNull();
        assertThat(SolutionRetrieval.class.getMethod(
                        "nearestInProjectDepartment", UUID.class, float[].class, double.class, int.class))
                .isNotNull();
        // nearestJiraTicketsOfProject (STORY-016) is the third method.
        assertThat(SolutionRetrieval.class.getDeclaredMethods()).hasSize(3);
        assertThat(SolutionRetrievalImpl.class.getDeclaredFields())
                .allSatisfy(field -> assertThat(field.getType()).isEqualTo(SolutionRetrievalRepository.class));
    }

    @ParameterizedTest
    @MethodSource("badArguments")
    void rejectsBadArgumentsBeforeQueryingJiraTickets_AC_016_4(UUID project, float[] vector, double minimum, int size) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> retrieval.nearestJiraTicketsOfProject(project, vector, minimum, size));
        verifyNoInteractions(repository);
    }

    @Test
    void takesNoUserAndEmbedsNothingForJiraTickets_AC_016_5() throws Exception {
        when(repository.nearestJiraTicketsOfProject(any(UUID.class), anyString(), anyDouble(), anyInt()))
                .thenReturn(List.of());

        assertThat(retrieval.nearestJiraTicketsOfProject(PROJECT, vector(), 0, 1))
                .isEmpty();
        verify(repository).nearestJiraTicketsOfProject(PROJECT, PgVector.literal(vector()), 0, 1);
        assertThat(SolutionRetrieval.class.getMethod(
                        "nearestJiraTicketsOfProject", UUID.class, float[].class, double.class, int.class))
                .isNotNull();
        assertThat(SolutionRetrievalImpl.class.getDeclaredFields())
                .hasSize(1)
                .allSatisfy(field -> assertThat(field.getType()).isEqualTo(SolutionRetrievalRepository.class));
    }

    @Test
    void returnsOnlyTheJiraKeyAndSimilarity_AC_016_2() {
        var row = mock(SolutionRetrievalRepository.JiraTicketRow.class);
        when(row.getIssueKey()).thenReturn("SUP-1");
        when(row.getSimilarity()).thenReturn(0.9);
        when(repository.nearestJiraTicketsOfProject(any(UUID.class), anyString(), anyDouble(), anyInt()))
                .thenReturn(List.of(row));

        assertThat(retrieval.nearestJiraTicketsOfProject(PROJECT, vector(), 0.5, 20))
                .containsExactly(new SimilarJiraTicket("SUP-1", 0.9));
        verify(repository).nearestJiraTicketsOfProject(PROJECT, PgVector.literal(vector()), 0.5, 20);
        assertThat(Arrays.stream(SimilarJiraTicket.class.getRecordComponents()).map(component -> component.getName()))
                .containsExactly("issueKey", "similarity");
    }

    private static float[] vector() {
        float[] vector = new float[1024];
        vector[0] = 1;
        return vector;
    }
}
