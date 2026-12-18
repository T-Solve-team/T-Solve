package vn.tsolve.ai.service;

import vn.tsolve.ai.dto.BatchDraft;

@FunctionalInterface
public interface BatchProgress {
    /** Reports a completed issue at a zero-based position. Return false to stop the batch. */
    boolean onIssueDone(int position, int done, int total, BatchDraft draft);
}
