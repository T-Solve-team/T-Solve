package vn.tsolve.jiraapp.dto;

import vn.tsolve.ai.dto.SensitiveKind;
import vn.tsolve.ai.dto.SolutionSection;

/** One sensitive text found in the Solution; only its masked excerpt leaves the server (jira-app AC-004.12). */
public record SensitiveText(SensitiveKind kind, String label, SolutionSection section, String maskedExcerpt) {}
