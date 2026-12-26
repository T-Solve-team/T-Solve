package vn.tsolve.ai.client;

import java.util.List;
import java.util.Map;
import vn.tsolve.ai.exception.AiUnavailableException;

/** Chat completion on T-Solve's chat model. Call it outside a transaction. */
public interface LlmClient {

    /**
     * The text of the model's answer. With a {@code jsonSchema} (may be {@code null}) the answer is constrained to it
     * and returned only when it is a JSON object.
     *
     * @throws AiUnavailableException when no usable answer comes back
     */
    String chat(List<ChatMessage> messages, Map<String, Object> jsonSchema);

    /**
     * {@link #chat} for a background batch: waits up to {@code AI_BATCH_PERMIT_WAIT} for a free slot (AC-009.8), so
     * never call it while a user waits.
     */
    default String chatInBatch(List<ChatMessage> messages, Map<String, Object> jsonSchema) {
        return chat(messages, jsonSchema);
    }

    /**
     * {@link #chat} for the suggestion job. It waits up to {@code AI_BATCH_PERMIT_WAIT} for any free slot
     * (AC-009.9). Never call it while a user waits.
     */
    default String chatInJob(List<ChatMessage> messages, Map<String, Object> jsonSchema) {
        return chat(messages, jsonSchema);
    }
}
