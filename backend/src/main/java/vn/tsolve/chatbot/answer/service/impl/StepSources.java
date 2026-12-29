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
    // ponytail: An estimate; tune with the golden set so paraphrases keep their steps.
    private static final double MIN_SUPPORTED_SHARE = 0.5;

    private StepSources() {}

    static String recite(String text, List<ChatbotSource> kept) {
        var result = new StringBuilder();
        boolean removed = false;
        for (String step : AFTER_CITATION.split(text)) {
            String corrected = reciteStep(step, kept);
            if (corrected.isEmpty()) {
                removed = true;
            } else {
                result.append(corrected);
            }
        }
        return removed ? result.toString().strip() : result.toString();
    }

    private static boolean supported(String step, List<ChatbotSource> kept) {
        // checkContacts must still judge contact advice against the source the model cited.
        if (ChatbotAnswerServiceImpl.CONTACT.matcher(step).find()) {
            return true;
        }
        var cited = Citations.of(step, kept);
        var content = withoutListNumber(MARKER.matcher(cited.text()).replaceAll(" "));
        var stepWords = words(content);
        if (cited.citations().isEmpty() || stepWords.size() < 3) {
            return true;
        }
        boolean hasVietnameseLetter = AnswerPrompt.VIETNAMESE_LETTER
                .matcher(Normalizer.normalize(content, Normalizer.Form.NFC))
                .find();
        return cited.citations().stream()
                .map(marker -> kept.get(marker.number() - 1).text())
                .anyMatch(source -> hasVietnameseLetter
                                != AnswerPrompt.VIETNAMESE_LETTER
                                        .matcher(Normalizer.normalize(source, Normalizer.Form.NFC))
                                        .find()
                        || matches(stepWords, source) / (double) stepWords.size() >= MIN_SUPPORTED_SHARE);
    }

    private static String reciteStep(String step, List<ChatbotSource> kept) {
        // checkContacts must judge contact advice against the source the model cited.
        if (ChatbotAnswerServiceImpl.CONTACT.matcher(step).find()) {
            return step;
        }
        var cited = Citations.of(step, kept);
        var stepWords = words(withoutListNumber(MARKER.matcher(cited.text()).replaceAll(" ")));
        if (cited.citations().isEmpty() || stepWords.size() < 3) {
            return step;
        }
        // Citations counts a repeated marker only once.
        var marker = MARKER.matcher(step);
        if (cited.citations().size() == 1 && marker.results().limit(2).count() == 1) {
            int number =
                    statingSource(stepWords, kept, cited.citations().getFirst().number());
            if (number != 0) {
                step = marker.replaceFirst("[" + number + "]");
            }
        }
        if (supported(step, kept)) {
            return step;
        }
        int number = statingSource(stepWords, kept, 0);
        if (number == 0) {
            return "";
        }
        String normalized = Citations.of(step, kept).text();
        marker = MARKER.matcher(normalized);
        marker.find();
        return normalized.substring(0, marker.start()) + "[" + number + "]"
                + MARKER.matcher(normalized.substring(marker.end()))
                        .replaceAll("")
                        .stripLeading();
    }

    private static int statingSource(Set<String> stepWords, List<ChatbotSource> kept, int citedNumber) {
        int best = 0;
        long bestCount = 0;
        // Zero searches all kept sources; MIN_SHARE already exceeds MIN_GAIN against a zero count.
        long citedCount = citedNumber == 0
                ? 0
                : matches(stepWords, kept.get(citedNumber - 1).text());
        for (var source : kept) {
            if (source.number() == citedNumber) {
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
            return best;
        }
        return 0;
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
