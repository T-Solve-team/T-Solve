package vn.tsolve.project.dto;

/** One Jira project of the Add projects list (STORY-012). */
public record JiraProjectResponse(String jiraProjectKey, String name, JiraProjectLink link) {}
