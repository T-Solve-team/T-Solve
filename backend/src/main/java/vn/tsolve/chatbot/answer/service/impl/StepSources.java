package vn.tsolve.chatbot.answer.service.impl;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class StepSources {
    // Keep adjacent markers together and leave the separator on the next step.
    static final Pattern AFTER_CITATION = Pattern.compile("(?<=\\][.!?]?)(?=\\s++[^\\s\\[])");
    // Match Citations.MARKER so code such as args[2] stays intact.
    private static final Pattern MARKER = Pattern.compile("(?<![\\p{L}\\p{N}_])\\[([1-9]\\d?)\\]");
    private static final Pattern SENTENCE_END = Pattern.compile("(?U)[.!?…;]\\s+|\\R");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{Nd}]+");
    // ponytail: Both thresholds are estimates. Word matching misses paraphrases.
    private static final double MIN_SHARE = 0.8;
    private static final double MIN_GAIN = 0.2;

    private StepSources() {}

    static String recite(String text, List<ChatbotSource> kept) {
        if (kept.size() < 2) {
            return text;
        }
        var result = new StringBuilder();
        for (String step : AFTER_CITATION.split(text)) {
            result.append(reciteStep(step, kept));
        }
        return result.toString();
    }

    private static String reciteStep(String step, List<ChatbotSource> kept) {
        // checkContacts must judge contact advice against the source the model cited.
        if (ChatbotAnswerServiceImpl.CONTACT.matcher(step).find()) {
            return step;
        }
        var cited = Citations.of(step, kept);
        // Citations counts a repeated marker only once.
        var marker = MARKER.matcher(step);
        if (cited.citations().size() != 1 || marker.results().limit(2).count() != 1) {
            return step;
        }
        var stepWords = words(withoutListNumber(marker.replaceFirst(" ")));
        if (stepWords.size() < 3) {
            return step;
        }
        int number = cited.citations().getFirst().number();
        int best = number;
        long bestCount = 0;
        long citedCount = matches(stepWords, kept.get(number - 1).text());
        for (var source : kept) {
            if (source.number() == number) {
                continue;
            }
            // One sentence must state the step: common words spread over a long page prove nothing.
            long count = SENTENCE_END
                    .splitAsStream(source.text())
                    .mapToLong(sentence -> matches(stepWords, sentence))
                    .max()
                    .orElse(0);
            if (count > bestCount) {
                best = source.number();
                bestCount = count;
            }
        }
        double total = stepWords.size();
        if (bestCount / total >= MIN_SHARE && (bestCount - citedCount) / total >= MIN_GAIN) {
            return marker.replaceFirst("[" + best + "]");
        }
        return step;
    }

    private static long matches(Set<String> stepWords, String text) {
        var textWords = words(text);
        return stepWords.stream().filter(textWords::contains).count();
    }

    static String withoutListNumber(String step) {
        return step.stripLeading().replaceFirst("^\\d+[.)]\\s+", "");
    }

    private static Set<String> words(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        return WORD.matcher(normalized).results().map(MatchResult::group).collect(Collectors.toSet());
    }
}
