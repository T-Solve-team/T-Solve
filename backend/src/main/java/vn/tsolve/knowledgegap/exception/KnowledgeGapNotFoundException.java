package vn.tsolve.knowledgegap.exception;

import java.util.Map;
import vn.tsolve.common.exception.NotFoundException;

/** Answered with 404 MSG04 for an unknown, out-of-scope or non-UUID Knowledge gap id (AC-003.9). */
public class KnowledgeGapNotFoundException extends NotFoundException {

    public KnowledgeGapNotFoundException() {
        super("MSG04", Map.of());
    }
}
