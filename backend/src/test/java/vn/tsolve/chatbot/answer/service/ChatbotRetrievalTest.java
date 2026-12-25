package vn.tsolve.chatbot.answer.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.chatbot.answer.service.impl.ChatbotSource;
import vn.tsolve.chatbot.source.service.WikiSources.WikiPassage;
import vn.tsolve.search.retrieval.dto.RetrievedSolution;
import vn.tsolve.search.retrieval.dto.RetrievedTicketSolution;

class ChatbotRetrievalTest {
    private final ChatbotRetrieval retrieval = new ChatbotRetrieval();

    private static RetrievedSolution ticket(String symptoms, String rootCause, String steps, double similarity) {
        return new RetrievedSolution(
                UUID.randomUUID(), symptoms, rootCause, steps, null, null, "PUBLISHED", similarity);
    }

    @Test
    void ranksNeedsUpdateSolutionsBySimilarityLikePublished_AC_019_1() {
        var needsUpdate = new RetrievedSolution(
                UUID.randomUUID(), "Old symptom", "Cause A", "Steps A", null, null, "NEEDS_UPDATE", 0.92);
        var published = ticket("New symptom", "Cause B", "Steps B", 0.85);
        var wiki = new WikiPassage(UUID.randomUUID(), "Guide", "Text", 0.88);

        var kept = retrieval.rank(List.of(published, needsUpdate), List.of(wiki), 5);

        assertThat(kept)
                .extracting(ChatbotSource::id)
                .containsExactly(needsUpdate.ticketId(), wiki.wikiDocumentId(), published.ticketId());
    }

    @Test
    void keepsTheMarginEdgeAndDropsSourcesFurtherBelowTheBest_AC_005_2_BUG_614() {
        var best = new WikiPassage(UUID.randomUUID(), "Projector guide", "How to borrow a projector.", 0.8);
        var edge = ticket("Borrow a projector", "Booking required", "Book a slot.", 0.7);
        var far = ticket("Projector is dark", "Lamp failed", "Replace the lamp.", 0.62);

        var kept = retrieval.rank(List.of(edge, far), List.of(best), 5);

        assertThat(kept).extracting(ChatbotSource::id).containsExactly(best.wikiDocumentId(), edge.ticketId());

        var projectTicket = new RetrievedTicketSolution(
                UUID.randomUUID(), "Dark screen", "Lamp failed", "Replace lamp.", null, null, "DEPARTMENT", 0.95);
        assertThat(retrieval.rankProject(List.of(projectTicket), List.of(best), 5))
                .extracting(ChatbotSource::id)
                .containsExactly(projectTicket.ticketId());
    }

    @Test
    void keepsWeakSourcesWithinTheMargin_AC_005_2_BUG_614() {
        var best = ticket("Sync fails", "Token expired", "Renew the token.", 0.55);
        var wiki = new WikiPassage(UUID.randomUUID(), "Sync guide", "Check the connection.", 0.52);
        var other = ticket("Sync stalls", "Job stopped", "Restart the job.", 0.5);

        var kept = retrieval.rank(List.of(best, other), List.of(wiki), 5);

        assertThat(kept)
                .extracting(ChatbotSource::id)
                .containsExactly(best.ticketId(), wiki.wikiDocumentId(), other.ticketId());
    }

    @Test
    void keepsTheMostSimilarOfTicketsWithTheSameSolution_AC_005_2_BUG_422() {
        var best = ticket("8 orders wait", "Token expired.", "1. New token.", 0.9);
        var sameFix = ticket("5 orders wait", " token  EXPIRED. ", "1. new token.", 0.85);
        var otherFix = ticket("HTTP 500", "Token expired.", "1. Restart the job.", 0.8);
        var wiki = new WikiPassage(UUID.randomUUID(), "Token guide", "Renew tokens yearly.", 0.82);

        var kept = retrieval.rank(List.of(best, sameFix, otherFix), List.of(wiki), 5);

        assertThat(kept)
                .extracting(ChatbotSource::id)
                .containsExactly(best.ticketId(), wiki.wikiDocumentId(), otherFix.ticketId());
        assertThat(kept).extracting(ChatbotSource::number).containsExactly(1, 2, 3);
    }

    @Test
    void keepsTicketsWhoseRootCauseDiffersOnlyByACode_AC_005_2_BUG_422() {
        var unauthorized = ticket("Sync fails", "HTTP 401 from the gateway.", "Renew the token.", 0.9);
        var serverError = ticket("Sync fails", "HTTP 500 from the gateway.", "Renew the token.", 0.8);

        assertThat(retrieval.rank(List.of(unauthorized, serverError), List.of(), 5))
                .hasSize(2);
    }

    @Test
    void mergesTicketsWithoutRootCauseAndSteps_AC_005_2() {
        var first = ticket("a", null, null, 0.9);
        var second = ticket("b", null, null, 0.8);

        assertThat(retrieval.rank(List.of(first, second), List.of(), 5))
                .extracting(ChatbotSource::id)
                .containsExactly(first.ticketId());
    }

    @Test
    void fillsTheLimitWithOtherSourcesAfterMerging_AC_005_2_BUG_422() {
        var tickets = List.of(
                ticket("a", "Same cause.", "Same steps.", 0.95),
                ticket("b", "Same cause.", "Same steps.", 0.94),
                ticket("c", "Cause C.", "Steps C.", 0.9),
                ticket("d", "Cause D.", "Steps D.", 0.85));

        var kept = retrieval.rank(tickets, List.of(), 2);

        assertThat(kept)
                .extracting(ChatbotSource::id)
                .containsExactly(tickets.get(0).ticketId(), tickets.get(2).ticketId());
    }
}
