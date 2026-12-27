package vn.tsolve.ai.service.impl;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** The writer's own text is always safe to return. A changed action is not. */
final class RewriteCheck {
    private static final Pattern VIETNAMESE_LETTER = Pattern.compile(
            "[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Pattern SENTENCE_BREAK = Pattern.compile("(?U)[.!?…;]\\s+|\\R");

    private RewriteCheck() {}

    static String keepMeaning(String original, String answer) {
        String source = fold(original);
        String rewritten = fold(answer);
        if (source.equals(original)
                && VIETNAMESE_LETTER
                        .matcher(Normalizer.normalize(answer, Normalizer.Form.NFC))
                        .find()) {
            return words(source).equals(words(rewritten)) ? rewritten : original;
        }
        return droppedSentence(source, rewritten) ? original : answer;
    }

    // ponytail: This word-overlap heuristic keeps the original after a heavy paraphrase.
    // It misses a changed word inside accented text.
    private static boolean droppedSentence(String source, String rewritten) {
        List<Set<String>> sentences = SENTENCE_BREAK
                .splitAsStream(source)
                .map(sentence -> Set.copyOf(words(sentence)))
                .filter(words -> !words.isEmpty())
                .toList();
        if (sentences.size() < 2) {
            return false;
        }
        Map<String, Integer> counts = new HashMap<>();
        for (var sentence : sentences) {
            sentence.forEach(word -> counts.merge(word, 1, Integer::sum));
        }
        Set<String> answer = Set.copyOf(words(rewritten));
        for (var sentence : sentences) {
            var unique = sentence.stream().filter(word -> counts.get(word) == 1).toList();
            if (unique.size() >= 3 && unique.stream().filter(answer::contains).count() * 3 < unique.size()) {
                return true;
            }
        }
        return false;
    }

    private static String fold(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
                .replaceAll("")
                .replace('đ', 'd')
                .replace('Đ', 'D');
    }

    private static List<String> words(String folded) {
        return WORD.matcher(folded.toLowerCase(Locale.ROOT))
                .results()
                .map(MatchResult::group)
                .toList();
    }
}
