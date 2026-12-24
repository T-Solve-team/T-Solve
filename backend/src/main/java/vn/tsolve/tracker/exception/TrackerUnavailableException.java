package vn.tsolve.tracker.exception;

import vn.tsolve.common.exception.CodedException;

/** The tracker's issues could not be read in full. It carries no cause and nothing of Jira's answer (AC-022.3). */
public class TrackerUnavailableException extends CodedException {

    public TrackerUnavailableException() {
        super("Tracker unavailable");
    }
}
