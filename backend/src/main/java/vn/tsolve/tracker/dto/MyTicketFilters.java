package vn.tsolve.tracker.dto;

import java.util.List;
import java.util.UUID;

public record MyTicketFilters(List<Project> projects) {

    public record Project(UUID projectId, String key, List<Status> statuses) {}

    public record Status(String id, String name) {}
}
