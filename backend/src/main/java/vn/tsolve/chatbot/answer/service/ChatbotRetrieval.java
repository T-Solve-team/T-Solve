package vn.tsolve.chatbot.answer.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import vn.tsolve.chatbot.answer.dto.CitedSolution;
import vn.tsolve.chatbot.answer.dto.TicketSolutionCitation;
import vn.tsolve.chatbot.answer.service.impl.ChatbotSource;
import vn.tsolve.chatbot.source.service.WikiSources.WikiPassage;
import vn.tsolve.search.retrieval.dto.RetrievedSolution;
import vn.tsolve.search.retrieval.dto.RetrievedTicketSolution;

@Component
public class ChatbotRetrieval {

    /** AC-005.2: tickets are fetched this many times the source limit, so merged duplicates leave room for others. */
    public static final int TICKET_CANDIDATES = 3;

    // ponytail: 0.10 is an estimate with no real-data measurements yet. Tune it with RagEvalRunner.
    private static final double SIMILARITY_MARGIN = 0.10;

    public List<ChatbotSource> rank(List<RetrievedSolution> solutions, List<WikiPassage> passages, int limit) {
        return rankSources(solutions.stream().map(ChatbotSource::of), passages, limit, SIMILARITY_MARGIN);
    }

    public List<ChatbotSource> rankProject(
            List<RetrievedTicketSolution> solutions, List<WikiPassage> passages, int limit) {
        return rankSources(solutions.stream().map(ChatbotSource::of), passages, limit, SIMILARITY_MARGIN);
    }

    /** RagEvalRunner needs the gap between the best and expected sources to tune the margin. */
    public List<ChatbotSource> rankAll(List<RetrievedSolution> solutions, List<WikiPassage> passages, int limit) {
        return rankSources(solutions.stream().map(ChatbotSource::of), passages, limit, Double.POSITIVE_INFINITY);
    }

    private List<ChatbotSource> rankSources(
            Stream<ChatbotSource> tickets, List<WikiPassage> passages, int limit, double margin) {
        List<ChatbotSource> candidates = new ArrayList<>();
        tickets.forEach(candidates::add);
        passages.stream().map(ChatbotSource::of).forEach(candidates::add);
        candidates.sort(Comparator.comparingDouble(ChatbotSource::similarity)
                .reversed()
                .thenComparingInt(source -> source.citation() instanceof TicketSolutionCitation ? 0 : 1));
        // AC-005.2: a ticket whose Solution repeats a kept one (same root cause and steps) is skipped.
        Set<String> seen = new HashSet<>();
        List<ChatbotSource> kept = new ArrayList<>();
        for (ChatbotSource source : candidates) {
            if (kept.size() == limit || candidates.getFirst().similarity() - source.similarity() > margin + 1e-9) {
                break;
            }
            if (source.citation() instanceof TicketSolutionCitation ticket && !seen.add(key(ticket.solution()))) {
                continue;
            }
            kept.add(source.numbered(kept.size() + 1));
        }
        return kept;
    }

    /**
     * Root cause and steps, lower case, spaces collapsed. Symptoms and scope stay out ("8 orders" and "5 orders" wait,
     * same fix); digits stay in, so "HTTP 401" and "HTTP 500" are two Solutions.
     */
    static String key(CitedSolution solution) {
        return normalize(solution.rootCause()) + "\n" + normalize(solution.resolutionSteps());
    }

    private static String normalize(String text) {
        return text == null
                ? ""
                : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
