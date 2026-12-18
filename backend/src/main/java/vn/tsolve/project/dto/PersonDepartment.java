package vn.tsolve.project.dto;

import java.util.UUID;

/**
 * An account with its Active Department public id and name, or {@code null} for both when the account belongs to no
 * Active Department (AC-015.2, AC-015.6).
 */
public record PersonDepartment(UUID accountId, String fullName, UUID departmentId, String departmentName) {}
