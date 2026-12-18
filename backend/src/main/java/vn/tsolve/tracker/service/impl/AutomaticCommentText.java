package vn.tsolve.tracker.service.impl;

import java.util.ArrayList;
import java.util.List;
import vn.tsolve.tracker.dto.CommentRun;

/**
 * The Automatic comment (WP18-5, AC-016.1): {@code T-Solve suggestion:}, the suggestion, the closing question, then
 * the two answer links on the words "Solved" and "Not solved".
 */
final class AutomaticCommentText {

    static final String CLOSING = "This is an automatic reply from T-Solve. Did this solve your problem?";
    static final String SOLVED = "Solved";
    static final String NOT_SOLVED = "Not solved";
    static final String SEPARATOR = " · ";

    // The closing paragraph and the link words; the URLs are ADF attributes, not text.
    private static final int RESERVED = CLOSING.length() + SOLVED.length() + SEPARATOR.length() + NOT_SOLVED.length();

    private AutomaticCommentText() {}

    static List<List<CommentRun>> paragraphs(String suggestedSolution, String solvedUrl, String notSolvedUrl) {
        List<List<CommentRun>> paragraphs = new ArrayList<>();
        for (String text : Msg80.paragraphs(suggestedSolution, RESERVED)) {
            paragraphs.add(List.of(CommentRun.text(text)));
        }
        paragraphs.add(List.of(CommentRun.text(CLOSING)));
        paragraphs.add(List.of(
                CommentRun.link(SOLVED, solvedUrl),
                CommentRun.text(SEPARATOR),
                CommentRun.link(NOT_SOLVED, notSolvedUrl)));
        return List.copyOf(paragraphs);
    }
}
