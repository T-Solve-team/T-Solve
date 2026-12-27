package vn.tsolve.tracker.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

    private static final Pattern LINE_BREAK = Pattern.compile("\\R");
    private static final Pattern FENCE = Pattern.compile("\\h*+```\\h*+[^`\\s]*+\\h*+");
    private static final Pattern INLINE_CODE = Pattern.compile("`[^`]*+`");
    private static final Pattern HEADING = Pattern.compile("^#{2,6} ");
    private static final Pattern BULLET = Pattern.compile("^\\* (?=(?:\\*\\*)?\\p{L}|`)");
    private static final String BOLD_NEIGHBOR = "[\\p{L}\\p{Nd}*/\\\\]";
    private static final Pattern BOLD = Pattern.compile(
            "(?<!" + BOLD_NEIGHBOR + ")\\*\\*(?![\\s/\\\\])([^*]++)(?<![\\s/\\\\])\\*\\*(?!" + BOLD_NEIGHBOR + ")");

    private static final String SOURCE = "(?:Giải pháp|Solution) ++(?:số ++|number ++|#)?+\\p{Nd}++";
    private static final String CITATION = "(?:(?:theo|see|from) )?" + SOURCE;
    private static final Pattern BRACKETED_SOURCE =
            Pattern.compile("(?iu) ?(?:\\(" + CITATION + "\\)|\\[" + CITATION + "\\])");
    private static final Pattern LEADING_SOURCE =
            Pattern.compile("(?iu)^(- |\\d++\\. |)" + SOURCE + "(?: *+[:.–—-](?: ++|$)|$)");
    private static final Pattern INLINE_SOURCE =
            Pattern.compile("(?<![\\p{L}\\p{Nd}])(?=[GS])(?iu:" + SOURCE + ")(?![\\p{L}\\p{Nd}]|\\.\\p{Nd})");
    // BUG-670: "số 1", "thứ hai" or "the second" names a source in any case; "giải pháp 2 lớp" does not
    private static final Pattern ORDINAL_SOURCE = Pattern.compile("(?iu)(?<![\\p{L}\\p{Nd}])(?:"
            + "(giải pháp|cách giải quyết) ++(?:số ++\\p{Nd}++|thứ ++(?:nhất|hai|ba|tư|bốn|năm|\\p{Nd}++))"
            + "|solution ++(?:number ++|#)\\p{Nd}++"
            + "|(?:the ++)?+(?:first|second|third|fourth|fifth) ++solution"
            + ")(?![\\p{L}\\p{Nd}]|\\.\\p{Nd})");

    private AutomaticCommentText() {}

    static List<List<CommentRun>> paragraphs(String suggestedSolution, String solvedUrl, String notSolvedUrl) {
        List<List<CommentRun>> paragraphs = new ArrayList<>();
        for (String text : Msg80.paragraphs(plainText(suggestedSolution), RESERVED)) {
            paragraphs.add(List.of(CommentRun.text(text)));
        }
        paragraphs.add(List.of(CommentRun.text(CLOSING)));
        paragraphs.add(List.of(
                CommentRun.link(SOLVED, solvedUrl),
                CommentRun.text(SEPARATOR),
                CommentRun.link(NOT_SOLVED, notSolvedUrl)));
        return List.copyOf(paragraphs);
    }

    /**
     * BUG-638: Jira shows Markdown literally and the Reporter cannot see the numbered sources.
     * Keep a doubtful sign because it can belong to a command.
     */
    private static String plainText(String suggestion) {
        StringJoiner result = new StringJoiner("\n");
        boolean fenced = false;
        for (String line : LINE_BREAK.split(suggestion)) {
            if (FENCE.matcher(line).matches()) {
                fenced = !fenced;
            } else if (fenced) {
                result.add(line);
            } else {
                String text = plainLine(line.strip());
                if (!text.isEmpty()) {
                    result.add(text);
                }
            }
        }
        return result.toString();
    }

    private static String plainLine(String line) {
        // Keep the delimiters so a bullet or bold can still surround inline code.
        Matcher code = INLINE_CODE.matcher(line);
        String text = code.replaceAll("``");
        text = HEADING.matcher(text).replaceFirst("");
        text = BULLET.matcher(text).replaceFirst("- ");
        text = BOLD.matcher(text).replaceAll("$1");
        text = BRACKETED_SOURCE.matcher(text).replaceAll("");
        Matcher leading = LEADING_SOURCE.matcher(text);
        if (leading.find()) {
            if (leading.end() == text.length()) {
                return "";
            }
            text = leading.replaceFirst("$1");
        }
        text = INLINE_SOURCE
                .matcher(text)
                .replaceAll(match -> match.group().startsWith("G") ? "Giải pháp này" : "this solution");

        text = ORDINAL_SOURCE
                .matcher(text)
                .replaceAll(match -> match.group(1) == null ? "this solution" : match.group(1) + " này");

        code.reset();
        return INLINE_CODE.matcher(text).replaceAll(span -> {
            code.find();
            return Matcher.quoteReplacement(code.group());
        });
    }
}
