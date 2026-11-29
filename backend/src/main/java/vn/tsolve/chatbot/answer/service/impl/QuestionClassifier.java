package vn.tsolve.chatbot.answer.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class QuestionClassifier {
    private static final Set<String> GREETINGS = Set.of(
            "hi",
            "hello",
            "hey",
            "thanks",
            "thank you",
            "thanks a lot",
            "thx",
            "ok thanks",
            "good morning",
            "good afternoon",
            "xin chào",
            "chào",
            "chào bạn",
            "cảm ơn",
            "cám ơn",
            "cảm ơn bạn",
            "cảm ơn nhiều");
    // \p{Cf} and the variation selectors catch the ZWJ, zero-width space and U+FE0F parts of emoji.
    private static final Pattern PUNCTUATION_AND_EMOJI =
            Pattern.compile("[\\p{P}\\p{So}\\p{Sk}\\p{Cf}\\x{FE00}-\\x{FE0F}]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Classification FALLBACK = new Classification(Category.QUESTION, "", "", Set.of());
    private final ObjectMapper json;

    QuestionClassifier(ObjectMapper json) {
        this.json = json;
    }

    static boolean isGreeting(String question) {
        String normalized = Normalizer.normalize(question, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        normalized = PUNCTUATION_AND_EMOJI.matcher(normalized).replaceAll(" ");
        return GREETINGS.contains(WHITESPACE.matcher(normalized).replaceAll(" ").trim());
    }

    Classification parse(String reply) {
        if (reply == null || reply.isBlank()) {
            return FALLBACK;
        }
        try {
            JsonNode data = json.reader()
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(reply);
            if (data == null || !data.path("category").isTextual()) {
                return FALLBACK;
            }
            Category category =
                    Category.valueOf(data.get("category").textValue().trim().toUpperCase(Locale.ROOT));
            if (category != Category.QUESTION) {
                return new Classification(category, "", "", Set.of());
            }
            JsonNode query = data.path("query");
            if (!query.isTextual() || query.textValue().isBlank()) {
                return FALLBACK;
            }
            JsonNode title = data.path("title");
            return new Classification(
                    category,
                    query.textValue().trim(),
                    title.isTextual() ? title.textValue().trim() : "",
                    wikiTypes(data.path("wikiTypes")));
        } catch (JsonProcessingException | IllegalArgumentException failure) {
            // A malformed classifier reply must not prevent a search or expose the reply in a log.
            return FALLBACK;
        }
    }

    /**
     * One or two known types plus OTHER, which holds every document published before types existed; anything else
     * is an empty set, which searches every type.
     */
    static Set<String> wikiTypes(JsonNode node) {
        if (!node.isArray() || node.isEmpty() || node.size() > 2) return Set.of();
        Set<String> types = new LinkedHashSet<>();
        for (JsonNode type : node) {
            String name = type.isTextual() ? type.textValue().trim().toUpperCase(Locale.ROOT) : "";
            if (!ClassifierPrompt.WIKI_TYPES.contains(name)) return Set.of();
            types.add(name);
        }
        types.add("OTHER");
        return Set.copyOf(types);
    }

    enum Category {
        GREETING,
        OFF_TOPIC,
        INJECTION,
        QUESTION
    }

    /** {@code title} names a new conversation (AC-009.9); empty unless the reply is a usable QUESTION. */
    /** {@code wikiTypes} routes the Wiki search (soft: WikiSources falls back to every type); empty searches all. */
    record Classification(Category category, String query, String title, Set<String> wikiTypes) {}
}
