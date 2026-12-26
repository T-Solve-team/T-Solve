package vn.tsolve.ai.client;

import java.util.List;
import vn.tsolve.ai.exception.AiUnavailableException;

/** bge-m3 embeddings. Call it outside a transaction. */
public interface EmbeddingClient {

    /** The length of every vector T-Solve stores (bge-m3). */
    int DIMENSIONS = 1024;

    /**
     * One vector of {@link #DIMENSIONS} per text, in the order of the texts; an empty list for no texts.
     *
     * @throws AiUnavailableException when no usable answer comes back
     */
    List<float[]> embed(List<String> texts);

    /**
     * {@link #embed} for Wiki indexing. It shares the batch slot limit and waits up to
     * {@code AI_BATCH_PERMIT_WAIT} for a free slot (AC-009.8).
     */
    default List<float[]> embedInBatch(List<String> texts) {
        return embed(texts);
    }

    /**
     * {@link #embed} for the suggestion job. It waits up to {@code AI_BATCH_PERMIT_WAIT} for any free slot
     * (AC-009.9). Never call it while a user waits.
     */
    default List<float[]> embedInJob(List<String> texts) {
        return embed(texts);
    }
}
