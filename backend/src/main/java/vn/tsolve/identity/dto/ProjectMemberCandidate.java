package vn.tsolve.identity.dto;

import java.util.UUID;

/** An Account that can be added to a Project (AC-017.2); {@code fullName} may be null. */
public record ProjectMemberCandidate(UUID accountId, String fullName, String email) {}
