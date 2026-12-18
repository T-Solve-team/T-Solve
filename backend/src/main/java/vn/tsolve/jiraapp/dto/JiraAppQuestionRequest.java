package vn.tsolve.jiraapp.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import vn.tsolve.chatbot.answer.dto.ChatbotQuestionRequest;
import vn.tsolve.chatbot.answer.dto.ChatbotTurnRequest;

/** The {@code ChatbotQuestion} of the contract, with the Jira App's limit of 10 earlier turns (AC-010.3). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraAppQuestionRequest(
        @NotBlank(message = "MSG01") @Size(max = 1000, message = "MSG02")
        String question,

        @Size(max = 10, message = "MSG02") List<ChatbotTurnRequest> history,
        @NotNull(message = "MSG01") UUID conversationId) {

    /** A question without its conversation id, as callers before KAN-554 built it. */
    public JiraAppQuestionRequest(String question, List<ChatbotTurnRequest> history) {
        this(question, history, null);
    }

    public ChatbotQuestionRequest toChatbotQuestion() {
        return new ChatbotQuestionRequest(question, history == null ? List.of() : history);
    }
}
