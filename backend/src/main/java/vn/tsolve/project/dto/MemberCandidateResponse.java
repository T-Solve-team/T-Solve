package vn.tsolve.project.dto;

import java.util.UUID;

/** An Account that can be added to the Project (AC-023.1). */
public record MemberCandidateResponse(UUID userId, String fullName, String email) {}
