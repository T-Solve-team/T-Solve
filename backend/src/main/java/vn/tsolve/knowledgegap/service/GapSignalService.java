package vn.tsolve.knowledgegap.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.knowledgegap.dto.GapSignalInput;

/** Stores a Knowledge gap signal and queues its grouping job after commit (STORY-001). */
public interface GapSignalService {

    /**
     * Validates and persists a signal in a new transaction, then queues {@code knowledge-gap.group} after commit.
     * Recording commits in its own transaction, independent of any caller transaction, queues the grouping job after
     * that commit, and is meant to be called from after-commit listeners.
     *
     * @return the newly stored signal id, or empty when ignored, duplicate, or storing failed
     */
    Optional<UUID> record(GapSignalInput input);

    /** Stores an Issue signal with the publisher's write so a storage failure rolls back both (AC-001.10). */
    void recordInCurrentTransaction(GapSignalInput input);
}
