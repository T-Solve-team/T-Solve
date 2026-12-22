package vn.tsolve.ticket.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.UUID;
import org.jobrunr.jobs.lambdas.JobRequest;
import vn.tsolve.ticket.service.impl.SolutionScopeCorrectionHandler;

/** One run of the Solution scope correction in one Workspace (D57). */
public record SolutionScopeCorrectionRequest(UUID workspaceId) implements JobRequest {
    @Override
    @JsonIgnore
    public Class<SolutionScopeCorrectionHandler> getJobRequestHandler() {
        return SolutionScopeCorrectionHandler.class;
    }
}
