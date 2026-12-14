package vn.tsolve.chatbot.answer.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;
import vn.tsolve.chatbot.answer.dto.ChatbotCitation;
import vn.tsolve.chatbot.answer.repository.AskConversationLinkRepository;
import vn.tsolve.chatbot.answer.repository.AskConversationLinkRepository.LogRow;
import vn.tsolve.chatbot.answer.service.AskConversationLinks;

@Service
public class AskConversationLinksImpl implements AskConversationLinks {

    private static final Logger log = LoggerFactory.getLogger(AskConversationLinksImpl.class);
    private static final TypeReference<List<ChatbotCitation>> CITATIONS = new TypeReference<>() {};

    private final AskConversationLinkRepository links;
    private final ObjectMapper json;

    public AskConversationLinksImpl(AskConversationLinkRepository links, ObjectMapper json) {
        this.links = links;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasAnswers(UUID conversationId, UUID projectId) {
        return links.hasAnswers(conversationId, projectId);
    }

    @Override
    @Transactional
    public void link(UUID conversationId, String issueKey) {
        links.link(conversationId, issueKey);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasLog(String issueKey) {
        return links.hasLog(issueKey);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AskLogEntry> logOf(String issueKey) {
        return links.logOf(issueKey).stream().map(this::entry).toList();
    }

    // An answer stored before its sources were kept, or with unreadable sources, is shown without them.
    private AskLogEntry entry(LogRow row) {
        List<ChatbotCitation> citations = List.of();
        if (row.citations() != null) {
            try {
                citations = json.readValue(row.citations(), CITATIONS);
            } catch (JsonProcessingException unreadable) {
                log.warn(
                        "Ask T-Solve sources unreadable: {}",
                        unreadable.getClass().getSimpleName());
            }
        }
        return new AskLogEntry(row.question(), row.askedAt(), row.outcome(), row.answerText(), citations);
    }
}
