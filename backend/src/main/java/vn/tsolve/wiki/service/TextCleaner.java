package vn.tsolve.wiki.service;

import java.text.Normalizer;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class TextCleaner {
    // PDFBox can emit NUL for unmapped glyphs, which PostgreSQL rejects (BUG-293).
    private static final Pattern INVISIBLE =
            Pattern.compile("[\\p{Cc}&&[^\\n\\t]]|[\\u200B-\\u200D\\u2060\\uFEFF\\u00AD]");
    private static final Pattern SPACES = Pattern.compile("(?<=[^ \\n]) {2,}");
    private static final Pattern TRAILING_SPACE = Pattern.compile("(?<! ) ++(?=\\n|\\z)");
    private static final Pattern HYPHENATED_WORD = Pattern.compile("(?<=\\p{L})-\\n(?=\\p{Ll})");
    private static final Pattern CONTENTS_LINE =
            Pattern.compile("(?m)^.*(?:\\.(?: *\\.){3}|… *…|·(?: *·){3}) *\\p{Nd}+$\\n?");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n{3,}");

    public String clean(String text) {
        String clean = INVISIBLE
                .matcher(text.replace("\r\n", "\n").replace('\r', '\n'))
                .replaceAll("");
        clean = Normalizer.normalize(clean, Normalizer.Form.NFC)
                .replace('\t', ' ')
                .replace('\u00a0', ' ');
        clean = SPACES.matcher(clean).replaceAll(" ");
        clean = TRAILING_SPACE.matcher(clean).replaceAll("");
        clean = CONTENTS_LINE.matcher(clean).replaceAll("");
        clean = HYPHENATED_WORD.matcher(clean).replaceAll("");
        clean = BLANK_LINES.matcher(clean).replaceAll("\n\n");
        return clean.isBlank() ? "" : clean;
    }
}
