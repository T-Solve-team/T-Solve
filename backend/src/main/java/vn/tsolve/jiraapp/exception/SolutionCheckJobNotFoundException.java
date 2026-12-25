package vn.tsolve.jiraapp.exception;

import java.util.Map;
import vn.tsolve.common.exception.NotFoundException;

public class SolutionCheckJobNotFoundException extends NotFoundException {
    public SolutionCheckJobNotFoundException() {
        super("MSG06", Map.of());
    }
}
