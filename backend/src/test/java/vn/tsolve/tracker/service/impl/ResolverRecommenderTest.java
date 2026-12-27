package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
import vn.tsolve.tracker.dto.Recommendation.Way;
import vn.tsolve.tracker.dto.TrackerUrgencyFields;
import vn.tsolve.tracker.dto.Urgency;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.service.impl.ResolverRecommender.Candidate;

/** STORY-023: who auto-assign picks, and that it never blocks the hand-over. */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ResolverRecommenderTest {

    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID AN = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID BINH = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID CHI = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final Instant NOW = Instant.parse("2026-12-28T02:00:00Z");
    private static final List<Double> WEIGHTS = List.of(0.0, 0.01, 0.03, 0.2);
    private static final List<Integer> LIMITS = List.of(4, 8, 24, 40);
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
    void picksTheResolverWithTheHighestSummedSimilarity_AC_023_1_AC_023_3_AC_023_15() {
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
        givenIssue("Medium");
        given(jira.openIssues(eq(ACCOUNT), eq("SUP"), any(), any())).willReturn(List.of(open("jira-an", "Medium")));

        // An knows it with 1.7; Binh has 0.95, below the minimum; jira-gone is no candidate.
        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP"))
                .contains(new Recommendation(
                        AN, "jira-an", Way.SIMILAR_TICKETS, new Urgency(3, Urgency.Source.PRIORITY)));
        verify(ports, never()).defaultResolver(any());
    }

    @Test
    void givesAMediumIssueToTheMoreSkilledAndAHighestOneToTheFree_AC_023_3() {
        List<Candidate> candidates =
                List.of(new Candidate("jira-an", 4.8, 0.9, 12, 4), new Candidate("jira-binh", 2.4, 0.9, 0, 0));

        assertThat(bySkill(candidates, 1)).contains("jira-an");
        assertThat(bySkill(candidates, 3)).contains("jira-an");
        assertThat(bySkill(candidates, 5)).contains("jira-binh");
    }

    @Test
    void countsWorkloadMoreForAHighIssueThanForALowOne_AC_023_3() {
        List<Candidate> candidates =
                List.of(new Candidate("jira-an", 3.0, 0.9, 10, 2), new Candidate("jira-binh", 2.0, 0.9, 2, 1));

        // Level 2: 2.9 against 1.98. Level 4: 1.0 against 1.6.
        assertThat(bySkill(candidates, 2)).contains("jira-an");
        assertThat(bySkill(candidates, 4)).contains("jira-binh");
    }

    @Test
    void neverGivesAnUrgentIssueToAFreeResolverWithLessThanHalfOfTheBestSkill_AC_023_3() {
        List<Candidate> candidates =
                List.of(new Candidate("jira-an", 8.0, 0.9, 30, 6), new Candidate("jira-binh", 1.6, 0.9, 0, 0));

        assertThat(bySkill(candidates, 5)).contains("jira-an");
    }

    @Test
    void breaksTiesBySkillThenWorkloadThenTheTopSimilarity_AC_023_4() {
        assertThat(bySkill(
                        List.of(new Candidate("jira-an", 1.0, 0.9, 3, 1), new Candidate("jira-binh", 1.5, 0.6, 3, 1)),
                        5))
                .contains("jira-binh");
        assertThat(bySkill(
                        List.of(new Candidate("jira-an", 1.5, 0.9, 3, 1), new Candidate("jira-binh", 1.5, 0.6, 2, 1)),
                        1))
                .contains("jira-binh");
        assertThat(bySkill(
                        List.of(new Candidate("jira-an", 1.5, 0.6, 3, 1), new Candidate("jira-binh", 1.5, 0.9, 3, 1)),
                        3))
                .contains("jira-binh");
    }

    @Test
    void reachesTheMinimumSkillDespiteFloatNoise_AC_023_3() {
        assertThat(bySkill(List.of(Candidate.of("jira-an", List.of(0.3, 0.6, 0.1), 0, 0)), 3))
                .contains("jira-an");
        assertThat(bySkill(List.of(Candidate.of("jira-an", List.of(0.99), 0, 0)), 3))
                .isEmpty();
    }

    @Test
    void givesAnIssueNobodyKnowsToTheLeastWork_AC_023_14() {
        givenCandidates();
        given(embeddings.embed(any())).willReturn(List.of(VECTOR));
        given(retrieval.nearestJiraTicketsOfProject(any(), any(), anyDouble(), anyInt()))
                .willReturn(List.of());
        givenIssue("High");
        // Two Highest Issues are more work than three Low ones.
        given(jira.openIssues(eq(ACCOUNT), eq("SUP"), any(), any()))
                .willReturn(List.of(
                        open("jira-an", "Highest"),
                        open("jira-an", "Highest"),
                        open("jira-binh", "Low"),
                        open("jira-binh", "Low"),
                        open("jira-binh", "Low")));

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP"))
                .contains(
                        new Recommendation(BINH, "jira-binh", Way.LEAST_WORK, new Urgency(4, Urgency.Source.PRIORITY)));
        verify(jira, never()).assignees(any(), any());
    }

    @Test
    void breaksALeastWorkTieByDefaultResolverThenOpenIssuesThenTheOldestAccount_AC_023_14() {
        Candidate an = new Candidate("jira-an", 0, 0, 4, 2);
        Candidate binh = new Candidate("jira-binh", 0, 0, 4, 1);
        Candidate chi = new Candidate("jira-chi", 0, 0, 4, 1);

        assertThat(ResolverRecommender.leastWork(List.of(an, binh, chi), "jira-an"::equals))
                .isEqualTo(an);
        assertThat(ResolverRecommender.leastWork(List.of(an, binh, chi), id -> false))
                .isEqualTo(binh);
        assertThat(ResolverRecommender.leastWork(List.of(chi, binh), id -> false))
                .isEqualTo(chi);
    }

    @Test
    void prefersALittleSkillToTheDefaultResolverOnALeastWorkTie_AC_023_14() {
        Candidate an = new Candidate("jira-an", 0, 0, 4, 1);
        Candidate binh = new Candidate("jira-binh", 0.8, 0.8, 4, 2);
        Candidate busy = new Candidate("jira-chi", 0.9, 0.9, 5, 1);

        assertThat(ResolverRecommender.leastWork(List.of(an, binh, busy), "jira-an"::equals))
                .isEqualTo(binh);
    }

    @Test
    void choosesTheDefaultResolverWhenEverybodyIsFree_AC_023_14() {
        givenCandidates();
        given(row.getIssueSummary()).willReturn(" ");
        given(row.getIssueDescription()).willReturn(null);
        givenIssue(null);
        given(jira.openIssues(any(), any(), any(), any())).willReturn(List.of());
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(BINH));

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP"))
                .contains(new Recommendation(BINH, "jira-binh", Way.LEAST_WORK, new Urgency(3, Urgency.Source.NONE)));
        verifyNoInteractions(embeddings, retrieval);
    }

    @Test
    void recommendsNobodyWithoutCandidates_AC_023_5() {
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of());

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP")).isEmpty();
        verifyNoInteractions(embeddings, retrieval, jira);
    }

    @Test
    void neverPicksAResolverWithoutALinkedJiraAccount_AC_023_5() {
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(AN));
        given(ports.jiraAccountId(AN)).willReturn(Optional.of(" "));

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP")).isEmpty();
        verifyNoInteractions(embeddings, retrieval, jira);
    }

    @Test
    void readsTheSlaOfTheIssueAndOfTheOpenOnes_AC_023_2_AC_023_13() {
        givenCandidates();
        given(embeddings.embed(any())).willReturn(List.of(VECTOR));
        given(jira.resolutionSlaField(ACCOUNT)).willReturn(Optional.of("customfield_10052"));
        given(jira.urgencyFields(ACCOUNT, "SUP-99", "customfield_10052"))
                .willReturn(new TrackerUrgencyFields(null, "Low", null, NOW));
        given(jira.openIssues(eq(ACCOUNT), eq("SUP"), any(), eq("customfield_10052")))
                .willReturn(
                        List.of(new TrackerUrgencyFields("jira-an", "Lowest", null, NOW), open("jira-binh", "High")));

        // An has one breached Issue (5), Binh one High Issue (4).
        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP"))
                .contains(new Recommendation(BINH, "jira-binh", Way.LEAST_WORK, new Urgency(5, Urgency.Source.SLA)));
    }

    @Test
    void goesOnWithoutSlaWhenTheFieldsCannotBeRead_AC_023_17(CapturedOutput output) {
        givenCandidates();
        given(embeddings.embed(any())).willReturn(List.of(VECTOR));
        given(jira.resolutionSlaField(ACCOUNT)).willThrow(new JiraRejectedException(403));
        given(jira.urgencyFields(ACCOUNT, "SUP-99", null))
                .willReturn(new TrackerUrgencyFields(null, "Highest", null, null));
        given(jira.openIssues(ACCOUNT, "SUP", Set.of("jira-an", "jira-binh"), null))
                .willReturn(List.of(open("jira-an", "Low")));

        assertThat(recommender(true).recommend(ACCOUNT, row, "SUP"))
                .hasValueSatisfying(
                        recommendation -> assertThat(recommendation.reason()).isEqualTo("LEAST_WORK:5:PRIORITY"));
        assertThat(output).contains("Auto-assign for SUP-99 without SLA: JiraRejectedException");
    }

    @Test
    void refusesWrongWeightsAndLimitsAtTheStart_AC_023_3_AC_023_12() {
        assertThatIllegalArgumentException().isThrownBy(() -> recommender(true, List.of(0.1), LIMITS));
        assertThatIllegalArgumentException().isThrownBy(() -> recommender(true, List.of(0.0, 0.1, -0.1, 0.2), LIMITS));
        assertThatIllegalArgumentException().isThrownBy(() -> recommender(true, WEIGHTS, List.of(8, 4, 24, 40)));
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
        // One more step works on every call: retrieval, assignees, the Issue, the open Issues.
        given(retrieval.nearestJiraTicketsOfProject(any(), any(), anyDouble(), anyInt()))
                .willThrow(new IllegalStateException("database"))
                .willReturn(List.of(new SimilarJiraTicket("SUP-1", 0.9)));
        given(jira.assignees(any(), any()))
                .willThrow(new JiraUnavailableException(503))
                .willReturn(Map.of("SUP-1", "jira-an"));
        given(jira.urgencyFields(any(), any(), any()))
                .willThrow(new JiraUnavailableException(503))
                .willReturn(new TrackerUrgencyFields(null, "High", null, null));
        given(jira.openIssues(any(), any(), any(), any())).willThrow(new JiraUnavailableException(0));

        ResolverRecommender recommender = recommender(true);
        for (int call = 0; call < 4; call++) {
            assertThat(recommender.recommend(ACCOUNT, row, "SUP")).isEmpty();
        }
        verify(jira).openIssues(any(), any(), any(), any());
    }

    @Test
    void callsNothingWhileAutoAssignIsOff_AC_023_8() {
        assertThat(recommender(false).recommend(ACCOUNT, row, "SUP")).isEmpty();

        verifyNoInteractions(embeddings, retrieval, jira, ports);
    }

    @Test
    void returnsNoNeighbourDetailInTheRecommendation_AC_023_9() {
        assertThat(Arrays.stream(Recommendation.class.getRecordComponents()).map(component -> component.getName()))
                .containsExactly("resolverId", "jiraAccountId", "way", "urgency");
    }

    private void givenCandidates() {
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(AN, BINH, CHI));
        given(ports.jiraAccountId(AN)).willReturn(Optional.of("jira-an"));
        given(ports.jiraAccountId(BINH)).willReturn(Optional.of("jira-binh"));
        given(ports.jiraAccountId(CHI)).willReturn(Optional.empty());
        lenient().when(ports.workingHours()).thenReturn(Optional.of(new UrgencyScaleTest.DefaultHours()));
    }

    private void givenIssue(String priority) {
        given(jira.urgencyFields(ACCOUNT, "SUP-99", null))
                .willReturn(new TrackerUrgencyFields(null, priority, null, null));
    }

    private static TrackerUrgencyFields open(String assignee, String priority) {
        return new TrackerUrgencyFields(assignee, priority, null, null);
    }

    private static Optional<String> bySkill(List<Candidate> candidates, int level) {
        return ResolverRecommender.bySkill(candidates, level, 1.0, WEIGHTS).map(Candidate::jiraAccountId);
    }

    private ResolverRecommender recommender(boolean enabled) {
        return recommender(enabled, WEIGHTS, LIMITS);
    }

    private ResolverRecommender recommender(boolean enabled, List<Double> weights, List<Integer> limits) {
        return new ResolverRecommender(
                embeddings,
                retrieval,
                jira,
                ports,
                Clock.fixed(NOW, ZoneOffset.UTC),
                enabled,
                0.5,
                1.0,
                weights,
                limits);
    }
}
