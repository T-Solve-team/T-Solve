package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.search.retrieval.dto.SimilarJiraTicket;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.Recommendation;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** STORY-023: who auto-assign picks, and that it never blocks the hand-over. */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ResolverRecommenderTest {

    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID AN = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID BINH = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID CHI = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final float[] VECTOR = new float[1024];

    @Mock
    private EmbeddingClient embeddings;

    @Mock
    private SolutionRetrieval retrieval;

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private IssueAssistPorts ports;

    private SuggestionResult row;

    @BeforeEach
    void setUp() {
        row = mock(SuggestionResult.class);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn("SUP-99");
        lenient().when(row.getIssueSummary()).thenReturn("VPN drops every hour");
        lenient().when(row.getIssueDescription()).thenReturn("Since Monday");
    }

    @Test
    void picksTheResolverWithTheHighestSummedSimilarity_AC_023_1_AC_023_3() {
        givenCandidates();
        given(embeddings.embed(List.of("VPN drops every hour\nSince Monday"))).willReturn(List.of(VECTOR));
        given(retrieval.nearestJiraTicketsOfProject(PROJECT_ID, VECTOR, 0.5, 20))
                .willReturn(List.of(
                        new SimilarJiraTicket("SUP-1", 0.9),
                        new SimilarJiraTicket("SUP-2", 0.8),
                        new SimilarJiraTicket("SUP-3", 0.95),
                        new SimilarJiraTicket("SUP-4", 0.7)));
        given(jira.assignees(ACCOUNT, List.of("SUP-1", "SUP-2", "SUP-3", "SUP-4")))
                .willReturn(Map.of("SUP-1", "jira-an", "SUP-2", "jira-an", "SUP-3", "jira-binh", "SUP-4", "jira-gone"));
        given(jira.openIssueCounts(eq(ACCOUNT), eq("SUP"), any())).willReturn(Map.of("jira-an", 1));

        Optional<Recommendation> result = recommender(true).recommend(ACCOUNT, row, "SUP");

        // An: 0.9 + 0.8 - 0.1 = 1.6; Binh: 0.95, below the minimum; jira-gone is no candidate.
        assertThat(result).hasValueSatisfying(recommendation -> {
            assertThat(recommendation.resolverId()).isEqualTo(AN);
            assertThat(recommendation.jiraAccountId()).isEqualTo("jira-an");
            assertThat(recommendation.score()).isCloseTo(1.6, offset(1e-9));
        });
    }

    @Test
    void breaksTiesByFewerOpenIssuesThenByTheTopSimilarity_AC_023_4() {
        // Binary-exact similarities, so equal scores are really equal.
        Map<String, List<Double>> equalScores = Map.of(
                "jira-an", List.of(0.5, 0.5),
                "jira-binh", List.of(0.75, 0.25),
                "jira-chi", List.of(0.875, 0.125));
        assertThat(ResolverRecommender.best(equalScores, Map.of(), 0.25, 1.0)
                        .map(ResolverRecommender.Scored::jiraAccountId))
                .contains("jira-chi");

        Map<String, List<Double>> loaded =
                Map.of("jira-an", List.of(0.5, 0.5, 0.25), "jira-chi", List.of(0.875, 0.125));
        assertThat(ResolverRecommender.best(loaded, Map.of("jira-an", 1), 0.25, 1.0)
                        .map(ResolverRecommender.Scored::jiraAccountId))
                .contains("jira-chi");

        Map<String, List<Double>> same = Map.of("jira-an", List.of(0.5, 0.5), "jira-binh", List.of(0.5, 0.5));
        assertThat(ResolverRecommender.best(same, Map.of("jira-an", 0, "jira-binh", 2), 0.0, 1.0)
                        .map(ResolverRecommender.Scored::jiraAccountId))
                .contains("jira-an");
    }

    @Test
    void breaksAFloatNoiseTieByOpenIssues_AC_023_4() {
        Map<String, List<Double>> similarities = Map.of("jira-an", List.of(0.5, 0.77), "jira-binh", List.of(0.5, 0.57));

        assertThat(ResolverRecommender.best(similarities, Map.of("jira-an", 2, "jira-binh", 0), 0.1, 1.0))
                .hasValueSatisfying(scored -> {
                    assertThat(scored.jiraAccountId()).isEqualTo("jira-binh");
                    assertThat(scored.score()).isEqualTo(1.07);
                });
    }

    @Test
    void reachesTheMinimumDespiteFloatNoise_AC_023_5() {
        assertThat(ResolverRecommender.best(Map.of("jira-an", List.of(0.5, 0.9)), Map.of("jira-an", 4), 0.1, 1.0))
                .hasValueSatisfying(scored -> {
                    assertThat(scored.jiraAccountId()).isEqualTo("jira-an");
                    assertThat(scored.score()).isEqualTo(1.0);
                });
    }

    @Test
    void recommendsNobodyBelowTheMinimumScore_AC_023_5() {
        assertThat(ResolverRecommender.best(Map.of("jira-an", List.of(0.6, 0.5)), Map.of("jira-an", 2), 0.1, 1.0))
                .isEmpty();
    }

    @Test
    void recommendsNobodyWithoutNeighboursOrCandidates_AC_023_5() {
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of());

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP")).isEmpty();
        verifyNoInteractions(embeddings, retrieval, jira);

        givenCandidates();
        given(embeddings.embed(any())).willReturn(List.of(VECTOR));
        given(retrieval.nearestJiraTicketsOfProject(any(), any(), anyDouble(), anyInt()))
                .willReturn(List.of());

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP")).isEmpty();
        verifyNoInteractions(jira);
    }

    @Test
    void neverPicksAResolverWithoutALinkedJiraAccount_AC_023_5() {
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(AN));
        given(ports.jiraAccountId(AN)).willReturn(Optional.of(" "));

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP")).isEmpty();
        verifyNoInteractions(embeddings, retrieval, jira);
    }

    @Test
    void skipsTheOpenIssueReadWhenNoNeighbourBelongsToACandidate_AC_023_5() {
        givenCandidates();
        given(embeddings.embed(any())).willReturn(List.of(VECTOR));
        given(retrieval.nearestJiraTicketsOfProject(any(), any(), anyDouble(), anyInt()))
                .willReturn(List.of(new SimilarJiraTicket("SUP-1", 0.9)));
        given(jira.assignees(ACCOUNT, List.of("SUP-1"))).willReturn(Map.of());

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP")).isEmpty();
        verify(jira, never()).openIssueCounts(any(), any(), any());
    }

    @Test
    void givesNoRecommendationAndLogsOnlyTheKeyWhenEmbeddingFails_AC_023_6_AC_023_9(CapturedOutput output) {
        givenCandidates();
        given(embeddings.embed(any())).willThrow(new AiUnavailableException());

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP")).isEmpty();
        assertThat(output).contains("Auto-assign for SUP-99 skipped: AiUnavailableException");
        assertThat(output).doesNotContain("VPN drops");
    }

    @Test
    void givesNoRecommendationWhenRetrievalOrJiraFails_AC_023_6() {
        givenCandidates();
        given(embeddings.embed(any())).willReturn(List.of(VECTOR));
        // First call: retrieval fails; second: the assignee read fails; third: the open issue read fails.
        given(retrieval.nearestJiraTicketsOfProject(any(), any(), anyDouble(), anyInt()))
                .willThrow(new IllegalStateException("database"))
                .willReturn(List.of(new SimilarJiraTicket("SUP-1", 0.9)));
        given(jira.assignees(any(), any()))
                .willThrow(new JiraUnavailableException(503))
                .willReturn(Map.of("SUP-1", "jira-an"));
        given(jira.openIssueCounts(any(), any(), any())).willThrow(new JiraUnavailableException(0));

        ResolverRecommender recommender = recommender(true);
        assertThat(recommender.recommend(ACCOUNT, row, "SUP")).isEmpty();
        assertThat(recommender.recommend(ACCOUNT, row, "SUP")).isEmpty();
        assertThat(recommender.recommend(ACCOUNT, row, "SUP")).isEmpty();
        verify(jira).openIssueCounts(any(), any(), any());
    }

    @Test
    void callsNothingWhileAutoAssignIsOff_AC_023_8() {
        assertThat(recommender(false).recommend(ACCOUNT, row, "SUP")).isEmpty();

        verifyNoInteractions(embeddings, retrieval, jira, ports);
    }

    @Test
    void returnsNoNeighbourDetailInTheRecommendation_AC_023_9() {
        assertThat(Arrays.stream(Recommendation.class.getRecordComponents()).map(component -> component.getName()))
                .containsExactly("resolverId", "jiraAccountId", "score");
    }

    private void givenCandidates() {
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(AN, BINH, CHI));
        given(ports.jiraAccountId(AN)).willReturn(Optional.of("jira-an"));
        given(ports.jiraAccountId(BINH)).willReturn(Optional.of("jira-binh"));
        given(ports.jiraAccountId(CHI)).willReturn(Optional.empty());
    }

    private ResolverRecommender recommender(boolean enabled) {
        return new ResolverRecommender(embeddings, retrieval, jira, ports, enabled, 0.5, 1.0, 0.1);
    }
}
