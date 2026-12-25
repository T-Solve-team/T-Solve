package vn.tsolve.ticket.dto;

import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;

/** The latest AI fill run of an Import Preview (AC-018.14): rows with a result out of the rows it marked. */
public record AiFillState(AiFillStatus status, int done, int total) {

    /** Null until AI fill is first started. */
    static AiFillState of(ImportPreview preview) {
        return preview.getAiFillStatus() == null
                ? null
                : new AiFillState(preview.getAiFillStatus(), preview.getAiFillDone(), preview.getAiFillTotal());
    }
}
