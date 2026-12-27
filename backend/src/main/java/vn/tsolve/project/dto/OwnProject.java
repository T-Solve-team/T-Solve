package vn.tsolve.project.dto;

import java.util.UUID;

/** An Active Project where a user is a Resolver or a Project Manager (tracker STORY-024). */
public record OwnProject(UUID projectId, String jiraProjectKey) {}
