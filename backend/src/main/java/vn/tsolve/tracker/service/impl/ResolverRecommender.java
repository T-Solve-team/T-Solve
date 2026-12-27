package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.common.workspace.WorkingHours;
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

/**
 * Chooses the Resolver of an Issue: first who solved similar tickets, then, the more urgent the Issue, who has the least
 * work (STORY-023, TR10). Only reads, never throws: any failure gives no recommendation, so the hand-over goes on with
 * the default Resolver (AC-023.6).
 */
@Component
class ResolverRecommender {

    private static final Logger log = LoggerFactory.getLogger(ResolverRecommender.class);
    private static final int MAX_NEIGHBOURS = 20;
    private static final int LEVELS_BELOW_HIGHEST = 4;
    /** A qualified Resolver has at least this part of the highest skill. */
    private static final double SKILL_SHARE = 0.5;

    private static final double FLOAT_NOISE = 1e-9;

    private final EmbeddingClient embeddings;
    private final SolutionRetrieval retrieval;
    private final TicketTrackerClient jira;
    private final IssueAssistPorts ports;
    private final Clock clock;
    private final boolean enabled;
    private final double minSimilarity;
    private final double minScore;
    private final List<Double> urgencyWeights;
    private final List<Integer> deadlineHours;

    @Autowired
    ResolverRecommender(
            EmbeddingClient embeddings,
            SolutionRetrieval retrieval,
            TicketTrackerClient jira,
            IssueAssistPorts ports,
            @Value("${tsolve.tracker.auto-assign.enabled:false}") boolean enabled,
            @Value("${tsolve.tracker.auto-assign.min-similarity:0.5}") double minSimilarity,
            @Value("${tsolve.tracker.auto-assign.min-score:1.0}") double minScore,
            @Value("${tsolve.tracker.auto-assign.urgency-weights:0,0.01,0.03,0.2}") List<Double> urgencyWeights,
            @Value("${tsolve.tracker.auto-assign.deadline-hours:4,8,24,40}") List<Integer> deadlineHours) {
        this(
                embeddings,
                retrieval,
                jira,
                ports,
                Clock.systemUTC(),
                enabled,
                minSimilarity,
                minScore,
                urgencyWeights,
                deadlineHours);
    }

    ResolverRecommender(
            EmbeddingClient embeddings,
            SolutionRetrieval retrieval,
            TicketTrackerClient jira,
            IssueAssistPorts ports,
            Clock clock,
            boolean enabled,
            double minSimilarity,
            double minScore,
            List<Double> urgencyWeights,
            List<Integer> deadlineHours) {
        if (urgencyWeights.size() != LEVELS_BELOW_HIGHEST
                || urgencyWeights.stream().anyMatch(weight -> weight < 0)) {
            throw new IllegalArgumentException("Auto-assign needs four urgency weights of at least 0");
        }
        if (deadlineHours.size() != LEVELS_BELOW_HIGHEST
                || !deadlineHours.stream().sorted().distinct().toList().equals(deadlineHours)) {
            throw new IllegalArgumentException("Auto-assign needs four rising deadline hours");
        }
        this.embeddings = embeddings;
        this.retrieval = retrieval;
        this.jira = jira;
        this.ports = ports;
        this.clock = clock;
        this.enabled = enabled;
        this.minSimilarity = minSimilarity;
        this.minScore = minScore;
        this.urgencyWeights = List.copyOf(urgencyWeights);
        this.deadlineHours = List.copyOf(deadlineHours);
    }

    /** The Resolver to assign when auto-assign is on and the Project has a candidate (AC-023.1, AC-023.5). */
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
        Map<String, UUID> resolvers = candidates(row.getProjectId());
        if (resolvers.isEmpty()) {
            return Optional.empty();
        }
        Map<String, List<Double>> similarities = similarities(account, row, resolvers.keySet());
        WorkingHours workingHours =
                ports.workingHours().orElseThrow(() -> new IllegalStateException("Working hours not available"));
        UrgencyScale scale = new UrgencyScale(workingHours, deadlineHours, clock.instant());
        String slaField = slaField(account, row);
        Urgency urgency = scale.of(jira.urgencyFields(account, row.getJiraIssueKey(), slaField));

        Map<String, Integer> workload = new HashMap<>();
        Map<String, Integer> openIssues = new HashMap<>();
        for (TrackerUrgencyFields open : jira.openIssues(account, projectKey, resolvers.keySet(), slaField)) {
            workload.merge(open.assigneeAccountId(), scale.of(open).level(), Integer::sum);
            openIssues.merge(open.assigneeAccountId(), 1, Integer::sum);
        }
        List<Candidate> candidates = new ArrayList<>();
        resolvers.forEach((accountId, resolverId) -> candidates.add(Candidate.of(
                accountId,
                similarities.getOrDefault(accountId, List.of()),
                workload.getOrDefault(accountId, 0),
                openIssues.getOrDefault(accountId, 0))));

        Optional<Candidate> skilled = bySkill(candidates, urgency.level(), minScore, urgencyWeights);
        Candidate chosen = skilled.orElseGet(() -> {
            UUID defaultResolver = ports.defaultResolver(row.getProjectId()).orElse(null);
            return leastWork(candidates, candidate -> resolvers.get(candidate).equals(defaultResolver));
        });
        return Optional.of(new Recommendation(
                resolvers.get(chosen.jiraAccountId()),
                chosen.jiraAccountId(),
                skilled.isPresent() ? Way.SIMILAR_TICKETS : Way.LEAST_WORK,
                urgency));
    }

    /**
     * Candidate Jira accountId → similarities of the tickets they solved. The assignees of the neighbours are held only
     * here (AC-023.9).
     */
    private Map<String, List<Double>> similarities(
            JiraAccount account, SuggestionResult row, Collection<String> candidates) {
        Map<String, List<Double>> similarities = new HashMap<>();
        String text = issueText(row);
        if (text.isEmpty()) {
            return similarities;
        }
        float[] vector = embeddings.embed(List.of(text)).getFirst();
        List<SimilarJiraTicket> neighbours =
                retrieval.nearestJiraTicketsOfProject(row.getProjectId(), vector, minSimilarity, MAX_NEIGHBOURS);
        if (neighbours.isEmpty()) {
            return similarities;
        }
        Map<String, String> assignees = jira.assignees(
                account, neighbours.stream().map(SimilarJiraTicket::issueKey).toList());
        for (SimilarJiraTicket neighbour : neighbours) {
            String assignee = assignees.get(neighbour.issueKey());
            if (assignee != null && candidates.contains(assignee)) {
                similarities.computeIfAbsent(assignee, key -> new ArrayList<>()).add(neighbour.similarity());
            }
        }
        return similarities;
    }

    /** The id of the Jira field with the SLA, or null: auto-assign then goes on without SLA (AC-023.17). */
    private String slaField(JiraAccount account, SuggestionResult row) {
        try {
            return jira.resolutionSlaField(account).orElse(null);
        } catch (JiraRejectedException | JiraUnavailableException e) {
            log.warn(
                    "Auto-assign for {} without SLA: {}",
                    row.getJiraIssueKey(),
                    e.getClass().getSimpleName());
            return null;
        }
    }

    /** Candidate Jira accountId → T-Solve user, in the order the users were added to T-Solve (AC-023.14). */
    private Map<String, UUID> candidates(UUID projectId) {
        Map<String, UUID> candidates = new LinkedHashMap<>();
        Set<UUID> resolvers = ports.resolvers(projectId);
        if (resolvers == null) {
            return candidates;
        }
        for (UUID resolver : resolvers) {
            ports.jiraAccountId(resolver)
                    .filter(id -> !id.isBlank())
                    .ifPresent(id -> candidates.putIfAbsent(id, resolver));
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
     * The best of the candidates who know the problem: at level 5 the lowest workload, below it the highest skill minus
     * the weighted workload (AC-023.3, AC-023.4). Empty when nobody has the skill.
     */
    static Optional<Candidate> bySkill(
            List<Candidate> candidates, int level, double minScore, List<Double> urgencyWeights) {
        double needed = Math.max(
                minScore,
                SKILL_SHARE
                        * candidates.stream()
                                .mapToDouble(Candidate::skill)
                                .max()
                                .orElse(0));
        Comparator<Candidate> lessWork =
                Comparator.comparingInt(Candidate::workload).reversed();
        Comparator<Candidate> first = level > urgencyWeights.size()
                ? lessWork
                : Comparator.comparingDouble(candidate -> candidate.value(urgencyWeights.get(level - 1)));
        return candidates.stream()
                .filter(candidate -> candidate.skill() + FLOAT_NOISE >= needed)
                .max(first.thenComparingDouble(Candidate::skill)
                        .thenComparing(lessWork)
                        .thenComparingDouble(Candidate::topSimilarity));
    }

    /** The candidate with the lowest workload; the first one stays first on a full tie (AC-023.14). */
    static Candidate leastWork(List<Candidate> candidates, Predicate<String> isDefaultResolver) {
        return candidates.stream()
                .min(Comparator.comparingInt(Candidate::workload)
                        .thenComparing(
                                Comparator.comparingDouble(Candidate::skill).reversed())
                        .thenComparing(candidate -> !isDefaultResolver.test(candidate.jiraAccountId()))
                        .thenComparingInt(Candidate::openIssues))
                .orElseThrow();
    }

    /** What auto-assign knows of a candidate; the skill is rounded so that float noise makes no difference. */
    record Candidate(String jiraAccountId, double skill, double topSimilarity, int workload, int openIssues) {

        static Candidate of(String jiraAccountId, List<Double> similarities, int workload, int openIssues) {
            double sum = similarities.stream().mapToDouble(Double::doubleValue).sum();
            double top =
                    similarities.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            return new Candidate(jiraAccountId, Math.round(sum * 100) / 100.0, top, workload, openIssues);
        }

        double value(double weight) {
            return Math.round((skill - weight * workload) * 10_000) / 10_000.0;
        }
    }
}
