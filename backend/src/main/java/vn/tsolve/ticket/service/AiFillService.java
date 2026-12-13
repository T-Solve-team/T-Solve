package vn.tsolve.ticket.service;

import vn.tsolve.ticket.dto.ImportPreviewResponse;

/** AI fill of the caller's own Import Preview (STORY-018). Another user's preview is reported as not found. */
public interface AiFillService {

    /** Marks up to 100 rows that need a Solution Drafting and queues one background job for them (AC-018.1). */
    ImportPreviewResponse start(String user, long previewId);

    /** Ends the running AI fill; rows drafted so far keep their draft (AC-018.8). */
    ImportPreviewResponse stop(String user, long previewId);

    /** Ends the runs of every user whose job was lost, so AI fill can be started again (AC-018.10). */
    void stopStuckRuns();
}
