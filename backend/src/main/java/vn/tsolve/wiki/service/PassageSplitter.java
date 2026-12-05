package vn.tsolve.wiki.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import vn.tsolve.wiki.entity.WikiDocumentType;

@Component
public class PassageSplitter {
    private static final int MAX_CHARACTERS = 1000;
    private static final int MAX_PASSAGES = 200;
    private static final int MIN_LETTERS_OR_DIGITS = 10;
    private static final Pattern PARAGRAPH_BREAK = Pattern.compile("\\R\\h*\\R");
    private static final Pattern LIST_ITEM = Pattern.compile("(?m)^\\h*(?:[-+*]|\\d{1,9}[.)])\\h+");
    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");

    public List<String> split(WikiDocumentType type, String title, String content) {
        String prefix = prefix(type, title, List.of());
        List<String> passages = new ArrayList<>();
        append(passages, content, content, MAX_CHARACTERS, false, offset -> prefix);
        return List.copyOf(passages);
    }

    public List<String> keepForIndex(WikiDocumentType type, String title, List<String> candidates) {
        int titleEnd = prefix(type, title, List.of()).length() - 1;
        var seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        var kept = new ArrayList<String>();
        for (String candidate : candidates) {
            String body = candidate.substring(candidate.indexOf('\n', titleEnd) + 1);
            long lettersOrDigits = body.codePoints()
                    .filter(Character::isLetterOrDigit)
                    .limit(MIN_LETTERS_OR_DIGITS)
                    .count();
            if (lettersOrDigits < MIN_LETTERS_OR_DIGITS) continue;
            if (!seen.add(WHITESPACE.matcher(body).replaceAll(""))) continue;
            kept.add(candidate);
            if (kept.size() == MAX_PASSAGES) break;
        }
        return List.copyOf(kept);
    }

    static String prefix(WikiDocumentType type, String title, List<String> headings) {
        String base = "[" + type.name().toLowerCase(Locale.ROOT) + "] " + title;
        return (headings.isEmpty() ? base : base + " > " + String.join(" > ", headings)) + "\n";
    }

    static void append(
            List<String> passages,
            String content,
            String projected,
            int maxCharacters,
            boolean typed,
            IntFunction<String> prefixAt) {
        int start = 0;
        while (start < content.length()) {
            if (Character.isWhitespace(content.charAt(start))) {
                start++;
                continue;
            }
            String prefix = prefixAt.apply(start);
            // ponytail: the plain path keeps its 1,000-character body and adds the prefix on top (at most ~1,220
            // characters, fine for bge-m3); the typed path counts the prefix in its 1,500.
            int budget = typed ? maxCharacters - prefix.length() : maxCharacters;
            if (budget <= 0) throw new IllegalArgumentException("Heading path exceeds the passage size");
            int end = Math.min(start + budget, content.length());
            if (end < content.length()) {
                end = boundary(content, start, end, typed);
                if (Character.isLowSurrogate(content.charAt(end))) end--;
                if (end == start) throw new IllegalArgumentException("Heading path leaves no space for text");
            }
            String body = projected.substring(start, end);
            passages.add(prefix + (typed ? body.replace("\0", "").strip() : body.stripTrailing()));
            start = end;
        }
    }

    private static int boundary(String content, int start, int limit, boolean typed) {
        if (typed) {
            int item = lastBreak(LIST_ITEM, content, start, limit);
            if (item > start) return item;
        }
        int paragraph = lastBreak(PARAGRAPH_BREAK, content, start, limit);
        if (paragraph > start) return paragraph;
        if (Character.isWhitespace(content.charAt(limit))) return limit;
        for (int index = limit - 1; index > start; index--) {
            if (Character.isWhitespace(content.charAt(index))) return index;
        }
        return limit;
    }

    private static int lastBreak(Pattern pattern, String content, int start, int limit) {
        var breaks = pattern.matcher(content).region(start, limit).useAnchoringBounds(false);
        int last = -1;
        while (breaks.find()) last = breaks.start();
        return last;
    }
}
