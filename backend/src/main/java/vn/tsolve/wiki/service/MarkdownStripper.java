package vn.tsolve.wiki.service;

import java.nio.CharBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class MarkdownStripper {
    static final Pattern FENCE = Pattern.compile("^ {0,3}(?<marker>\\x60{3,}|~{3,})(.*)", Pattern.MULTILINE);
    private static final Pattern PROTECTED =
            Pattern.compile("(?m)" + FENCE + "|(?<comment><!--)|(?<escape>\\\\\\p{Punct})"
                    + "|(?<!\\x60)(?<ticks>\\x60+)(?!\\x60)(?<code>.+?)(?<!\\x60)\\k<ticks>(?!\\x60)");
    private static final Pattern LINK = Pattern.compile("!?\\[((?:[^\\[\\]\\n]|\\[[^\\[\\]\\n]*\\])*)\\]\\(");
    private static final Pattern QUOTE = Pattern.compile("(?m)^ {0,3}(?:> ?)+");
    private static final Pattern RULE = Pattern.compile("(?m)^\\h*(?:-{3,}|\\*{3,}|_{3,})\\h*(?:\\n|$)");
    private static final Pattern SETEXT = Pattern.compile("(?m)(?<=\\S)\\n( {0,3}(?:=+|-+)\\h*(?:\\n|$))");
    private static final Pattern HEADING = Pattern.compile("(?m)^ {0,3}#{1,6}(?:\\h+|$)(.*)");
    private static final Pattern HEADING_END = Pattern.compile("(?:^|\\h+)#+\\h*$");
    private static final Pattern REPLACEMENT = Pattern.compile("(?i:<br\\h*/?>)|&(?:amp|lt|gt|quot|#39|nbsp);");
    private static final Map<String, Character> ENTITIES =
            Map.of("&amp;", '&', "&lt;", '<', "&gt;", '>', "&quot;", '"', "&#39;", '\'', "&nbsp;", ' ');
    private static final Pattern TRAILING_SPACE = Pattern.compile("(?m)[ \\t\\x00]+$");
    private static final String WORD = "\\p{L}\\p{M}\\p{N}_";
    // A `*` after a letter, a digit, `/` or a word's own `_` is a product or a glob, not emphasis (AC-008.7, BUG-517).
    private static final String NOT_LITERAL = "(?<![\\p{L}\\p{M}\\p{N}*/])(?<![\\p{L}\\p{M}\\p{N}]_)";
    private static final Pattern[] EMPHASIS = {
        paired("***", NOT_LITERAL, "(?!\\*)"),
        paired("**", NOT_LITERAL, "(?!\\*)"),
        paired("*", NOT_LITERAL, "(?!\\*)"),
        paired("___", "(?<![" + WORD + "])", "(?![" + WORD + "])"),
        paired("__", "(?<![" + WORD + "])", "(?![" + WORD + "])"),
        paired("_", "(?<![" + WORD + "])", "(?![" + WORD + "])"),
        paired("~~", "(?<!~)", "(?!~)")
    };

    public String strip(String markdown) {
        return project(markdown).replace("\0", "").strip();
    }

    static boolean commentContinues(String line, boolean inComment) {
        int start = 0;
        if (inComment) {
            int end = line.indexOf("-->");
            if (end < 0) return true;
            start = end + 3;
        }
        var tokens = PROTECTED.matcher(line).useAnchoringBounds(false).useTransparentBounds(true);
        tokens.region(start, line.length());
        while (tokens.find()) {
            if (tokens.group("comment") == null) continue;
            int end = line.indexOf("-->", tokens.end());
            if (end < 0) return true;
            tokens.region(end + 3, line.length());
        }
        return false;
    }

    // Keep source offsets so a Markdown span can be removed even when a passage boundary falls inside it.
    String project(String markdown) {
        char[] visible = markdown.toCharArray();
        char[] syntax = visible.clone();
        protect(markdown, syntax, visible);
        var source = CharBuffer.wrap(syntax);

        var links = LINK.matcher(source);
        while (links.find()) {
            int end = linkEnd(syntax, links.end());
            if (end < 0) continue;
            if (syntax[links.start()] == '!') {
                erase(syntax, visible, links.start(), end);
            } else {
                erase(syntax, visible, links.start(), links.start(1));
                erase(syntax, visible, links.end(1), end);
            }
        }

        for (Pattern line : new Pattern[] {QUOTE, RULE, SETEXT}) {
            var matches = line.matcher(source);
            while (matches.find()) {
                int group = line == SETEXT ? 1 : 0;
                erase(syntax, visible, matches.start(group), matches.end(group));
            }
        }
        var headings = HEADING.matcher(source);
        while (headings.find()) {
            erase(syntax, visible, headings.start(), headings.start(1));
            var closing = HEADING_END.matcher(headings.group(1));
            if (closing.find()) erase(syntax, visible, headings.start(1) + closing.start(), headings.end());
        }
        for (Pattern pattern : EMPHASIS) {
            var spans = pattern.matcher(source);
            while (spans.find()) {
                erase(syntax, visible, spans.start(), spans.start(1));
                erase(syntax, visible, spans.end(1), spans.end());
            }
        }
        var replacements = REPLACEMENT.matcher(source);
        while (replacements.find()) {
            visible[replacements.start()] = ENTITIES.getOrDefault(replacements.group(), ' ');
            Arrays.fill(visible, replacements.start() + 1, replacements.end(), '\0');
        }
        return TRAILING_SPACE.matcher(CharBuffer.wrap(visible)).replaceAll(match -> "\0"
                .repeat(match.end() - match.start()));
    }

    private static void protect(String markdown, char[] syntax, char[] visible) {
        var tokens = PROTECTED.matcher(markdown).useAnchoringBounds(false).useTransparentBounds(true);
        while (tokens.find()) {
            int end = tokens.end();
            String marker = tokens.group("marker");
            if (marker != null) {
                var closing =
                        FENCE.matcher(markdown).region(end, markdown.length()).useAnchoringBounds(false);
                while (closing.find()) {
                    if (closing.group(1).startsWith(marker) && closing.group(2).isBlank()) {
                        Arrays.fill(visible, closing.start(), lineEnd(markdown, closing.end()), '\0');
                        break;
                    }
                }
                Arrays.fill(visible, tokens.start(), lineEnd(markdown, end), '\0');
                end = closing.hasMatch() ? lineEnd(markdown, closing.end()) : markdown.length();
            } else if (tokens.group("comment") != null) {
                int closing = markdown.indexOf("-->", end);
                if (closing < 0) continue;
                end = closing + 3;
                Arrays.fill(visible, tokens.start(), end, '\0');
            } else if (tokens.group("escape") != null) {
                visible[tokens.start()] = '\0';
            } else {
                Arrays.fill(visible, tokens.start(), tokens.start("code"), '\0');
                Arrays.fill(visible, tokens.end("code"), end, '\0');
            }
            hideSyntax(syntax, tokens.start(), end);
            tokens.region(end, markdown.length());
        }
    }

    private static int lineEnd(String text, int end) {
        return end < text.length() && text.charAt(end) == '\n' ? end + 1 : end;
    }

    private static int linkEnd(char[] text, int start) {
        int depth = 1;
        for (int i = start; i < text.length && text[i] != '\n'; i++) {
            if (text[i] == '(') depth++;
            if (text[i] == ')' && --depth == 0) return i + 1;
        }
        return -1;
    }

    private static Pattern paired(String marker, String before, String after) {
        String delimiter = Pattern.quote(marker);
        return Pattern.compile(
                before + delimiter + "(?=\\S)((?:(?!\\n\\h*\\n).)+?)(?<=\\S)" + delimiter + after, Pattern.DOTALL);
    }

    private static void erase(char[] syntax, char[] visible, int start, int end) {
        hideSyntax(syntax, start, end);
        Arrays.fill(visible, start, end, '\0');
    }

    private static void hideSyntax(char[] syntax, int start, int end) {
        for (int i = start; i < end; i++) {
            if (syntax[i] != '\n') syntax[i] = '\0';
        }
    }
}
