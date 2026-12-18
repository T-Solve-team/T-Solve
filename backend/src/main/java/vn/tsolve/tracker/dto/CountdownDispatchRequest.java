package vn.tsolve.tracker.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jobrunr.jobs.lambdas.JobRequest;
import vn.tsolve.tracker.service.impl.CountdownDispatchHandler;

public record CountdownDispatchRequest() implements JobRequest {
    @Override
    @JsonIgnore
    public Class<CountdownDispatchHandler> getJobRequestHandler() {
        return CountdownDispatchHandler.class;
    }
}
