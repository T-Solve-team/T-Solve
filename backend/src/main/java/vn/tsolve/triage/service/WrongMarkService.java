package vn.tsolve.triage.service;

import vn.tsolve.triage.dto.WrongMarkRequest;

/** A Resolver marks the suggestion of an issue wrong (STORY-008). */
public interface WrongMarkService {

    /** Stores one mark per Ticket source of the suggestion and signals each Ticket; throws a coded error otherwise. */
    void mark(String user, String issueKey, WrongMarkRequest request);
}
