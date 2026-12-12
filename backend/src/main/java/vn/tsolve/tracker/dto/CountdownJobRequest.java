package vn.tsolve.tracker.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.UUID;
import org.jobrunr.jobs.lambdas.JobRequest;
import vn.tsolve.tracker.service.impl.CountdownJobHandler;

public record CountdownJobRequest(UUID workspaceId) implements JobRequest {
    @Override
    @JsonIgnore
    public Class<CountdownJobHandler> getJobRequestHandler() {
        return CountdownJobHandler.class;
    }
}
