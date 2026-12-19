package vn.tsolve.tracker.service.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.search.retrieval.dto.SimilarJiraTicket;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.Recommendation;
import vn.tsolve.tracker.entity.SuggestionResult;

/**
 * Picks the Resolver who resolved the past tickets most similar to an Issue (STORY-023, TR10). Only reads, never
 * throws: any failure gives no recommendation, so the hand-over goes on with the default Resolver (AC-023.6).
 */
@Component
class ResolverRecommender {

    private static final Logger log = LoggerFactory.getLogger(ResolverRecommender.class);
    private static final int MAX_NEIGHBOURS = 20;

    private final EmbeddingClient embeddings;
    private final SolutionRetrieval retrieval;
    private final TicketTrackerClient jira;
    private final IssueAssistPorts ports;
    private final boolean enabled;
    private final double minSimilarity;
    private final double minScore;
    private final double loadPenalty;

    ResolverRecommender(
            EmbeddingClient embeddings,
            SolutionRetrieval retrieval,
            TicketTrackerClient jira,
            IssueAssistPorts ports,
            @Value("${tsolve.tracker.auto-assign.enabled:false}") boolean enabled,
            @Value("${tsolve.tracker.auto-assign.min-similarity:0.5}") double minSimilarity,
            @Value("${tsolve.tracker.auto-assign.min-score:1.0}") double minScore,
            @Value("${tsolve.tracker.auto-assign.load-penalty:0.1}") double loadPenalty) {
        this.embeddings = embeddings;
        this.retrieval = retrieval;
        this.jira = jira;
        this.ports = ports;
        this.enabled = enabled;
        this.minSimilarity = minSimilarity;
        this.minScore = minScore;
        this.loadPenalty = loadPenalty;
    }

    /** The best candidate when auto-assign is on and their score reaches the minimum (AC-023.1 to AC-023.5). */
    Optional<Recommendation> recommend(JiraAccount account, SuggestionResult row, String projectKey) {
        if (!enabled) {
            return Optional.empty();
        }
        try {
            return compute(account, row, projectKey);
        } catch (RuntimeException e) {
            log.warn(
                    "Auto-assign for {} skipped: {}",
                    row.getJiraIssueKey(),
                    e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<Recommendation> compute(JiraAccount account, SuggestionResult row, String projectKey) {
        String text = issueText(row);
        Map<String, UUID> candidates = candidates(row.getProjectId());
        if (text.isEmpty() || candidates.isEmpty()) {
            return Optional.empty();
        }
        float[] vector = embeddings.embed(List.of(text)).getFirst();
        List<SimilarJiraTicket> neighbours =
                retrieval.nearestJiraTicketsOfProject(row.getProjectId(), vector, minSimilarity, MAX_NEIGHBOURS);
        if (neighbours.isEmpty()) {
            return Optional.empty();
        }
        Map<String, String> assignees = jira.assignees(
                account, neighbours.stream().map(SimilarJiraTicket::issueKey).toList());
        // A neighbour's assignee counts only when they are a candidate; the map holds nothing past this call
        // (AC-023.9).
        Map<String, List<Double>> similarities = new LinkedHashMap<>();
        for (SimilarJiraTicket neighbour : neighbours) {
            String assignee = assignees.get(neighbour.issueKey());
            if (assignee != null && candidates.containsKey(assignee)) {
                similarities.computeIfAbsent(assignee, key -> new ArrayList<>()).add(neighbour.similarity());
            }
        }
        if (similarities.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Integer> open = jira.openIssueCounts(account, projectKey, similarities.keySet());
        return best(similarities, open, loadPenalty, minScore)
                .map(scored -> new Recommendation(
                        candidates.get(scored.jiraAccountId()), scored.jiraAccountId(), scored.score()));
    }

    /** Candidate Jira accountId → T-Solve user: the Project's Resolvers with a linked Jira account (AC-023.1). */
    private Map<String, UUID> candidates(UUID projectId) {
        Set<UUID> resolvers = ports.resolvers(projectId);
        Map<String, UUID> candidates = new HashMap<>();
        if (resolvers == null) {
            return candidates;
        }
        for (UUID resolver : resolvers) {
            ports.jiraAccountId(resolver).filter(id -> !id.isBlank()).ifPresent(id -> candidates.put(id, resolver));
        }
        return candidates;
    }

    private static String issueText(SuggestionResult row) {
        List<String> parts = new ArrayList<>();
        for (String part : List.of(nullToEmpty(row.getIssueSummary()), nullToEmpty(row.getIssueDescription()))) {
            if (!part.isBlank()) {
                parts.add(part.strip());
            }
        }
        return String.join("\n", parts);
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    /**
     * Score = summed similarity minus {@code loadPenalty} per open Issue, rounded to the timeline's two decimals;
     * ties go to fewer open Issues, then to the more similar top neighbour (AC-023.3, AC-023.4).
     * Empty when the best rounded score is below {@code minScore} (AC-023.5).
     */
    static Optional<Scored> best(
            Map<String, List<Double>> similarities, Map<String, Integer> open, double loadPenalty, double minScore) {
        List<Scored> scored = new ArrayList<>();
        similarities.forEach((accountId, values) -> {
            int openCount = open.getOrDefault(accountId, 0);
            double sum = values.stream().mapToDouble(Double::doubleValue).sum();
            double top = values.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            double score = Math.round((sum - loadPenalty * openCount) * 100) / 100.0;
            scored.add(new Scored(accountId, score, openCount, top));
        });
        return scored.stream()
                .max(Comparator.comparingDouble(Scored::score)
                        .thenComparing(Comparator.<Scored>comparingInt(Scored::openCount)
                                .reversed())
                        .thenComparingDouble(Scored::topSimilarity))
                .filter(best -> best.score() >= minScore);
    }

    record Scored(String jiraAccountId, double score, int openCount, double topSimilarity) {}
}
