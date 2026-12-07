package vn.tsolve.identity.dto;

import java.util.UUID;

public record ActiveJiraProject(UUID projectId, String jiraProjectId, String jiraProjectKey, String departmentName) {}
