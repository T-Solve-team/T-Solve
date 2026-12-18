package vn.tsolve.notification.job;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jobrunr.jobs.lambdas.JobRequest;

public record NotificationRetentionRequest() implements JobRequest {
    @Override
    @JsonIgnore
    public Class<NotificationRetentionJobHandler> getJobRequestHandler() {
        return NotificationRetentionJobHandler.class;
    }
}
