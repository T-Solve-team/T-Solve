package vn.tsolve.project.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.hibernate.validator.constraints.UniqueElements;

/** The people to add to a Project, all with the same role (AC-023.4, AC-023.5). */
public record AddProjectMembersRequest(
        @NotNull ProjectMemberResponse.Role role,
        @NotNull @Size(min = 1, max = 50) @UniqueElements List<@NotNull UUID> userIds) {}
