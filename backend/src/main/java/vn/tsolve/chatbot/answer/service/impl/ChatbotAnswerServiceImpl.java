package vn.tsolve.chatbot.answer.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.ai.client.ChatMessage;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse.Outcome;
import vn.tsolve.chatbot.answer.dto.ChatbotAskRequest;
import vn.tsolve.chatbot.answer.dto.ChatbotCitation;
import vn.tsolve.chatbot.answer.dto.ChatbotQuestionRequest;
import vn.tsolve.chatbot.answer.dto.ChatbotTurnRequest;
import vn.tsolve.chatbot.answer.entity.AnswerSource;
import vn.tsolve.chatbot.answer.entity.ChatbotAnswer;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent.Source;
import vn.tsolve.chatbot.answer.repository.ChatbotAnswerRepository;
import vn.tsolve.chatbot.answer.service.ChatbotAnswerService;
import vn.tsolve.chatbot.answer.service.ChatbotRetrieval;
import vn.tsolve.chatbot.conversation.service.ChatConversationService;
import vn.tsolve.chatbot.exception.ChatbotProjectNotActiveException;
import vn.tsolve.chatbot.rating.entity.ChatbotRating;
import vn.tsolve.chatbot.rating.exception.ChatbotAnswerNotFoundException;
import vn.tsolve.chatbot.source.service.WikiSources;
import vn.tsolve.chatbot.source.service.WikiSources.WikiPassage;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.service.UserDetailService;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;
import vn.tsolve.ticket.service.ProjectAccess;

@Service
public class ChatbotAnswerServiceImpl implements ChatbotAnswerService {
    // The classifier may use at most 1/3 of the remaining ask budget (BUG-329).
    private static final long CLASSIFIER_SHARE = 3;
    private static final int TITLE_LIMIT = 60;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    // "cuộc gọi" is a call in an app, such as a Teams call, not advice to call someone.
    private static final Pattern CONTACT =
            Pattern.compile("(?iU)\\b(?:liên hệ|(?<!cuộc )gọi|máy lẻ|contact|call|hotline)\\b");
    // Exclude citation numbers. A step can name more than one team or extension.
    private static final Pattern CONTACT_DETAIL =
            Pattern.compile("(?U)\\b(?<!\\[)\\d+\\b|\\b[A-Z]{2,}\\b|(?<=(?i:contact|liên hệ|call|gọi) )\\p{Lu}\\p{L}+");
    // Keep adjacent markers together and leave the separator on the next step.
    private static final Pattern AFTER_CITATION = Pattern.compile("(?<=\\][.!?]?)(?=\\s++[^\\s\\[])");
    private final EmbeddingClient embeddings;
    private final LlmClient llm;
    private final SolutionRetrieval solutions;
    private final WikiSources wiki;
    private final ChatbotRetrieval retrieval;
    private final ChatbotAnswerRepository answers;
    private final ChatConversationService conversations;
    private final TransactionTemplate transaction;
    private final Executor executor;
    private final double minSimilarity;
    private final int sourceLimit;
    private final long timeoutNanos;
    private final QuestionClassifier classifier;
    private final ProjectAccess projects;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final UserDetailService users;
    private final ProjectService projectDetails;
    private final ObjectMapper json;

    @Autowired
    public ChatbotAnswerServiceImpl(
            EmbeddingClient embeddings,
            LlmClient llm,
            SolutionRetrieval solutions,
            WikiSources wiki,
            ChatbotRetrieval retrieval,
            ChatbotAnswerRepository answers,
            ChatConversationService conversations,
            PlatformTransactionManager transactionManager,
            ObjectMapper json,
            @Qualifier("applicationTaskExecutor") Executor executor,
            @Value("${CHATBOT_MIN_SIMILARITY:0.65}") double minSimilarity,
            @Value("${CHATBOT_SOURCE_LIMIT:5}") int sourceLimit,
            @Value("${CHATBOT_ASK_TIMEOUT:60s}") String timeout,
            // Optional, so a context without the ticket module or a Clock bean still answers web questions (BUG-320).
            ObjectProvider<ProjectAccess> projects,
            ObjectProvider<Clock> clock,
            ApplicationEventPublisher events,
            UserDetailService users,
            ProjectService projectDetails) {
        this(
                embeddings,
                llm,
                solutions,
                wiki,
                retrieval,
                answers,
                conversations,
                transactionManager,
                json,
                executor,
                minSimilarity,
                sourceLimit,
                DurationStyle.detectAndParse(timeout),
                projects.getIfAvailable(),
                clock.getIfAvailable(Clock::systemUTC),
                events,
                users,
                projectDetails);
    }

    ChatbotAnswerServiceImpl(
            EmbeddingClient embeddings,
            LlmClient llm,
            SolutionRetrieval solutions,
            WikiSources wiki,
            ChatbotRetrieval retrieval,
            ChatbotAnswerRepository answers,
            ChatConversationService conversations,
            PlatformTransactionManager transactionManager,
            ObjectMapper json,
            Executor executor,
            double minSimilarity,
            int sourceLimit,
            Duration timeout,
            ProjectAccess projects,
            Clock clock,
            ApplicationEventPublisher events,
            UserDetailService users,
            ProjectService projectDetails) {
        if (!Double.isFinite(minSimilarity)
                || minSimilarity < 0
                || minSimilarity > 1
                || sourceLimit < 1
                || timeout.isNegative()
                || timeout.isZero()) {
            throw new IllegalArgumentException("Invalid chatbot settings");
        }
        this.embeddings = embeddings;
        this.llm = llm;
        this.solutions = solutions;
        this.wiki = wiki;
        this.retrieval = retrieval;
        this.answers = answers;
        this.conversations = conversations;
        this.transaction = new TransactionTemplate(transactionManager);
        this.executor = executor;
        this.minSimilarity = minSimilarity;
        this.sourceLimit = sourceLimit;
        this.timeoutNanos = timeout.toNanos();
        this.classifier = new QuestionClassifier(json);
        this.json = json;
        this.projects = projects;
        this.clock = clock;
        this.events = events;
        this.users = users;
        this.projectDetails = projectDetails;
    }

    @Override
    public ChatbotAnswerResponse ask(TSolveUser user, ChatbotAskRequest request) {
        // AC-013.4: an unknown conversation is refused on the request thread, before any AI call.
        List<ChatbotTurnRequest> history =
                request.chatSessionId() == null ? List.of() : conversations.history(user.id(), request.chatSessionId());
        UUID chatSessionId = request.chatSessionId() == null ? null : UUID.fromString(request.chatSessionId());
        // BUG-373: stored turns are not request input, so they skip the AC-007.3 length check.
        return answer(
                request.question(),
                history,
                (vector, deadline) -> {
                    var tickets =
                            solutions.nearest(vector, minSimilarity, sourceLimit * ChatbotRetrieval.TICKET_CANDIDATES);
                    var passages = wiki.nearest(user, vector, minSimilarity, sourceLimit);
                    remaining(deadline);
                    return retrieval.rank(tickets, passages, sourceLimit);
                },
                (question, outcome, text) -> new ChatbotAnswer(user.id(), question, outcome, text),
                // AC-013.1, AC-013.3: the turn is stored in the transaction of its chatbot_answer row.
                (saved, citations, title) -> conversations.record(
                        user.id(),
                        chatSessionId,
                        title,
                        saved.getId(),
                        saved.getQuestion(),
                        saved.getOutcome(),
                        saved.getAnswerText(),
                        citations),
                () -> Optional.ofNullable(users.getDetail(user.id(), user).department())
                        .map(DepartmentRefResponse::departmentId));
    }

    @Override
    public ChatbotAnswerResponse askForProject(
            UUID projectId, UUID conversationId, Optional<TSolveUser> reader, ChatbotQuestionRequest request) {
        // AC-012.4: refused before any AI call.
        if (projectId == null || projects == null || !projects.isActive(projectId)) {
            throw new ChatbotProjectNotActiveException();
        }
        return answer(
                request.question(),
                request.history(),
                (vector, deadline) -> {
                    var tickets = solutions.nearestInProjectDepartment(
                            projectId, vector, minSimilarity, sourceLimit * ChatbotRetrieval.TICKET_CANDIDATES);
                    // AC-012.1: a linked asker reads what they may view on the web; anyone else Company-wide only.
                    List<WikiPassage> passages = reader.isPresent()
                            ? wiki.nearest(reader.get(), vector, minSimilarity, sourceLimit)
                            : wiki.nearestCompanyWide(vector, minSimilarity, sourceLimit);
                    remaining(deadline);
                    return retrieval.rankProject(tickets, passages, sourceLimit);
                },
                (question, outcome, text) ->
                        ChatbotAnswer.forProject(projectId, conversationId, question, outcome, text),
                // AC-013.12: a Jira App question has no web conversation; its sources are kept on the answer for the
                // issue's conversation log (jira-app AC-015.16).
                (saved, citations, title) -> {
                    saved.keepCitations(citationsJson(citations));
                    return null;
                },
                () -> projectDetails.findDepartmentPublicId(projectId));
    }

    @Override
    @Transactional
    public void rateForProject(UUID projectId, UUID answerId, ChatbotRating rating) {
        if (projectId == null
                || answerId == null
                || rating == null
                || answers.updateProjectRating(answerId, projectId, rating, Instant.now(clock)) == 0) {
            throw new ChatbotAnswerNotFoundException();
        }
    }

    /** Finds and ranks the sources for one embedded question. */
    private interface Sources {
        List<ChatbotSource> find(float[] vector, long deadline);
    }

    private interface Row {
        ChatbotAnswer of(String question, String outcome, String text);
    }

    /** Stores the turn of a saved answer in the same transaction and returns its conversation id, or null. */
    private interface Turn {
        UUID record(ChatbotAnswer saved, List<ChatbotCitation> citations, String title);
    }

    private String citationsJson(List<ChatbotCitation> citations) {
        try {
            return json.writerFor(new TypeReference<List<ChatbotCitation>>() {}).writeValueAsString(citations);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Citations could not be stored", e);
        }
    }

    private record GapSignal(float[] vector, Supplier<Optional<UUID>> departmentId) {}

    private ChatbotAnswerResponse answer(
            String asked,
            List<ChatbotTurnRequest> history,
            Sources sources,
            Row row,
            Turn turn,
            Supplier<Optional<UUID>> departmentId) {
        long deadline = System.nanoTime() + timeoutNanos;
        String question = asked.trim();
        if (QuestionClassifier.isGreeting(question)) {
            return save(
                    turn,
                    row.of(question, Outcome.GREETING.name(), ""),
                    Outcome.GREETING,
                    List.of(),
                    null,
                    deadline,
                    null);
        }
        var classification = classifier.parse(classify(ClassifierPrompt.messages(question, history), deadline));
        remaining(deadline);
        Outcome refused =
                switch (classification.category()) {
                    case GREETING -> Outcome.GREETING;
                    case OFF_TOPIC -> Outcome.OFF_TOPIC;
                    case INJECTION -> Outcome.INJECTION;
                    case QUESTION -> null;
                };
        if (refused != null) {
            return save(turn, row.of(question, refused.name(), ""), refused, List.of(), null, deadline, null);
        }
        String title = history.isEmpty() ? title(classification.title()) : null;
        // BUG-331: a first question is embedded as asked, so a lossy rewrite cannot drop an error code from it.
        // The private rewrite only resolves a follow-up against the history; without one the old fallback stays.
        String retrievalText;
        if (history.isEmpty()) {
            retrievalText = question;
        } else if (!classification.query().isEmpty()) {
            retrievalText = classification.query();
        } else {
            retrievalText = history.getLast().question().trim() + "\n" + question;
        }
        float[] vector =
                callAi(() -> embeddings.embed(List.of(retrievalText)), deadline).getFirst();
        // Fail fast before the vector search if embedding has exhausted the deadline.
        remaining(deadline);

        // Keep database access on the request thread so it retains the request's Workspace database.
        List<ChatbotSource> kept = sources.find(vector, deadline);
        remaining(deadline);

        if (kept.isEmpty()) {
            return save(
                    turn,
                    row.of(question, Outcome.NO_SOURCE.name(), ""),
                    Outcome.NO_SOURCE,
                    List.of(),
                    title,
                    deadline,
                    new GapSignal(vector, departmentId));
        }
        var messages = AnswerPrompt.messages(question, history, kept);
        String text = callAi(() -> llm.chat(messages, null), deadline);
        remaining(deadline);
        var cited = Citations.of(text, kept);
        // The reminder pushes a small model to cite, so a reply saying the sources do not answer is final:
        // a retry made it cite every source while saying none fits.
        boolean noAnswer = AnswerPrompt.refuses(text);
        if (!noAnswer && !cited.answers()) {
            var retryMessages = AnswerPrompt.retryMessages(messages, text);
            text = callAi(() -> llm.chat(retryMessages, null), deadline);
            remaining(deadline);
            noAnswer = AnswerPrompt.refuses(text);
            cited = Citations.of(text, kept);
        }
        // Check the final reply only. A valid marker on an unsupported step is not a reason to ask for more markers.
        if (!noAnswer && cited.answers()) {
            cited = checkContacts(question, text, kept, cited);
        }
        // AC-014.1: `cited` means the marker is in the stored text, and a NO_SOURCE stores no text.
        boolean answered = !noAnswer && cited.answers();
        var citedNumbers =
                cited.citations().stream().map(ChatbotCitation::number).collect(Collectors.toSet());
        List<AnswerSource> stored = kept.stream()
                .map(source -> source.stored(answered && citedNumbers.contains(source.number())))
                .toList();
        if (!answered) {
            return save(
                    turn,
                    row.of(question, Outcome.NO_SOURCE.name(), "").withSources(stored),
                    Outcome.NO_SOURCE,
                    List.of(),
                    title,
                    deadline,
                    new GapSignal(vector, departmentId));
        }
        return save(
                turn,
                row.of(question, Outcome.ANSWERED.name(), cited.text()).withSources(stored),
                Outcome.ANSWERED,
                cited.citations(),
                title,
                deadline,
                null);
    }

    private static Citations checkContacts(String question, String text, List<ChatbotSource> kept, Citations cited) {
        boolean asksForContact = CONTACT.matcher(question).find();
        if (!asksForContact && !CONTACT.matcher(cited.text()).find()) {
            return cited;
        }
        StringBuilder supported = new StringBuilder();
        for (String step : AFTER_CITATION.split(text)) {
            var part = Citations.of(step, kept);
            String content = part.text().stripLeading().replaceFirst("^\\d+[.)]\\s+", "");
            // A direct reply can be just "113 [1]". A number later in an unrelated step can be a floor.
            boolean directReply =
                    asksForContact && CONTACT_DETAIL.matcher(content).lookingAt();
            if (!directReply && !CONTACT.matcher(content).find()) {
                supported.append(step);
                continue;
            }
            var details = CONTACT_DETAIL
                    .matcher(content)
                    .results()
                    .map(match -> match.group())
                    .toList();
            boolean supportedByCitation = part.citations().stream()
                    .map(marker -> kept.get(marker.number() - 1).text())
                    .filter(source -> CONTACT.matcher(source).find())
                    .anyMatch(source -> List.of(source.split("(?U)\\W+")).containsAll(details));
            if (supportedByCitation) {
                supported.append(step);
            }
        }
        return supported.length() == text.length()
                ? cited
                : Citations.of(supported.toString().strip(), kept);
    }

    /** AC-009.9: one line of at most 60 characters, or null when the classifier wrote none. */
    private static String title(String title) {
        String line = WHITESPACE.matcher(title).replaceAll(" ").trim();
        if (line.isEmpty()) {
            return null;
        }
        return line.codePointCount(0, line.length()) <= TITLE_LIMIT
                ? line
                : line.substring(0, line.offsetByCodePoints(0, TITLE_LIMIT));
    }

    private ChatbotAnswerResponse save(
            Turn turn,
            ChatbotAnswer answer,
            Outcome outcome,
            List<ChatbotCitation> citations,
            String title,
            long deadline,
            GapSignal gap) {
        return transaction.execute(status -> {
            remaining(deadline);
            ChatbotAnswer saved = answers.save(answer);
            remaining(deadline);
            // Flush before checking the deadline so a slow insert can still be rolled back.
            answers.flush();
            UUID chatSessionId = turn.record(saved, citations, title);
            var response = new ChatbotAnswerResponse(
                    saved.getId(), outcome, saved.getAnswerText(), citations, chatSessionId, title);
            // This check covers the inserts and flushes; COMMIT itself is not bounded by the ask deadline.
            remaining(deadline);
            if (gap != null) {
                List<UUID> departmentIds =
                        gap.departmentId().get().map(List::of).orElseGet(List::of);
                remaining(deadline);
                events.publishEvent(new ChatbotKnowledgeGapEvent(
                        saved.getId(),
                        saved.getQuestion(),
                        gap.vector(),
                        departmentIds,
                        saved.getProjectId(),
                        Source.valueOf(saved.getSource()),
                        saved.getCreatedAt()));
            }
            return response;
        });
    }

    /**
     * BUG-329, BUG-330: the classifier fails open. It gets a third of the remaining ask budget, so a slow reply still
     * leaves time for the search; a timeout or any other failure returns {@code null}, which parses as QUESTION.
     */
    private String classify(List<ChatMessage> messages, long deadline) {
        long budget = remaining(deadline) / CLASSIFIER_SHARE;
        try {
            return CompletableFuture.supplyAsync(() -> llm.chat(messages, ClassifierPrompt.CLASSIFIER_SCHEMA), executor)
                    .orTimeout(budget, TimeUnit.NANOSECONDS)
                    .join();
        } catch (RuntimeException failure) {
            // No log: the failure may carry the question or the reply.
            return null;
        }
    }

    private <T> T callAi(Supplier<T> call, long deadline) {
        long budget = remaining(deadline);
        try {
            return CompletableFuture.supplyAsync(call, executor)
                    .orTimeout(budget, TimeUnit.NANOSECONDS)
                    .join();
        } catch (CompletionException | RejectedExecutionException failure) {
            // No cause: a provider failure must never carry request or response content to the error handler.
            throw new AiUnavailableException();
        }
    }

    private static long remaining(long deadline) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
            throw new AiUnavailableException();
        }
        return remaining;
    }
}
