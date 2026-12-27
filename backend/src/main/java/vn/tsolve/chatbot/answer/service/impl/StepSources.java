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
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{Nd}]+");
    // ponytail: Both thresholds are estimates. Word matching misses paraphrases.
    private static final double MIN_SHARE = 0.8;
    private static final double MIN_GAIN = 0.2;
    // The CHATBOT_MIN_SIMILARITY default measured in KAN-377. A lower server setting keeps weaker sources.
    private static final double DEFAULT_MIN_SIMILARITY = 0.65;
    // ponytail: Word matching misses synonyms. Ask the model to verify if false refusals show up.
    private static final double MAX_UNRELATED_SHARE = 1.0 / 3;
    private static final Pattern ASK_WHOM =
            Pattern.compile("(?iU)\\b(?:(?:gọi|báo|liên\\s+hệ|hỏi|tìm|gặp)\\s+(?:cho\\s+)?"
                    + "(?:ai|số\\s+nào|bộ\\s+phận\\s+nào|phòng\\s+nào)"
                    + "|whom?|số\\s+nào|máy\\s+lẻ\\s+nào|which\\s+(?:number|extension|team))\\b");
    private static final Set<String> COMMON_WORDS =
            words("thì bị ở của cho khi và là có không được cả giữa hai tôi công ty máy phòng tầng nhà gọi làm gì "
                    + "the a is in on my do i we to call contact should when for");

    private StepSources() {}

    static String recite(String text, List<ChatbotSource> kept) {
        if (kept.size() < 2) {
            return text;
        }
        var sources = kept.stream().map(source -> words(source.text())).toList();
        var result = new StringBuilder();
        for (String step : AFTER_CITATION.split(text)) {
            result.append(reciteStep(step, kept, sources));
        }
        return result.toString();
    }

    private static String reciteStep(String step, List<ChatbotSource> kept, List<Set<String>> sources) {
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
        long citedCount = 0;
        for (var source : kept) {
            var sourceWords = sources.get(source.number() - 1);
            long count = stepWords.stream().filter(sourceWords::contains).count();
            if (source.number() == number) {
                citedCount = count;
            }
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

    static String dropUnrelatedSteps(String question, String retrievalText, String text, List<ChatbotSource> kept) {
        if (!ASK_WHOM.matcher(Normalizer.normalize(question, Normalizer.Form.NFC))
                .find()) {
            return text;
        }
        // A follow-up can ask whom to call without repeating the problem.
        var ask = ASK_WHOM.matcher(Normalizer.normalize(retrievalText, Normalizer.Form.NFC));
        var problem = words(ask.replaceAll(" ")).stream()
                .filter(word ->
                        !COMMON_WORDS.contains(word) && !word.codePoints().allMatch(Character::isDigit))
                .toList();
        if (problem.isEmpty()) {
            return text;
        }
        boolean marked = hasNonAsciiLetter(retrievalText);
        var unrelated = kept.stream()
                .filter(source -> source.similarity() < DEFAULT_MIN_SIMILARITY)
                .filter(source -> hasNonAsciiLetter(source.text()) == marked)
                .filter(source -> isUnrelated(problem, source.text()))
                .map(ChatbotSource::number)
                .collect(Collectors.toSet());
        if (unrelated.isEmpty()) {
            return text;
        }
        var result = new StringBuilder();
        for (String step : AFTER_CITATION.split(text)) {
            var cited = Citations.of(step, kept).citations();
            if (cited.isEmpty() || cited.stream().anyMatch(citation -> !unrelated.contains(citation.number()))) {
                result.append(step);
            }
        }
        return result.length() == text.length() ? text : result.toString().strip();
    }

    private static boolean isUnrelated(List<String> problem, String text) {
        var source = words(text);
        long matches = problem.stream().filter(source::contains).count();
        return (double) matches / problem.size() <= MAX_UNRELATED_SHARE;
    }

    private static boolean hasNonAsciiLetter(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC);
        return normalized.codePoints().anyMatch(c -> c > 127 && Character.isLetter(c));
    }

    static String withoutListNumber(String step) {
        return step.stripLeading().replaceFirst("^\\d+[.)]\\s+", "");
    }

    private static Set<String> words(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        return WORD.matcher(normalized).results().map(MatchResult::group).collect(Collectors.toSet());
    }
}
