package vn.tsolve.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record UserDetailResponse(
        UUID id,
        String fullName,
        String email,
        List<Role> roles,
        List<DepartmentRefResponse> departments,
        AccountStatus status,
        Instant lastSignInAt,
        AccountSource source,
        DeactivationReason deactivationReason,
        boolean handoverOpen,
        boolean isCurrentUser,
        List<UUID> ticketResolverProjectIds,
        List<UserProjectResponse> projects,
        List<SpaceRefResponse> managedSpaces) {
    public static UserDetailResponse from(
            UserAccountResponse account,
            boolean isCurrentUser,
            List<UUID> ticketResolverProjectIds,
            List<UserProjectResponse> projects,
            List<SpaceRefResponse> managedSpaces) {
        return new UserDetailResponse(
                account.id(),
                account.fullName(),
                account.email(),
                account.roles(),
                account.departments(),
                account.status(),
                account.lastSignInAt(),
                account.source(),
                account.deactivationReason(),
                account.handoverOpen(),
                isCurrentUser,
                ticketResolverProjectIds,
                projects,
                managedSpaces);
    }
}
