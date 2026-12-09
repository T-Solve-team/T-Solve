package vn.tsolve.identity.service.impl;

import static vn.tsolve.identity.service.impl.HandoverChoices.choices;
import static vn.tsolve.identity.service.impl.HandoverChoices.matchesSpaces;
import static vn.tsolve.identity.service.impl.HandoverChoices.uuid;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;
import vn.tsolve.identity.dto.UserAccountResponse;
import vn.tsolve.identity.dto.UserDetailResponse;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse.ProjectOption;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse.SpaceOption;
import vn.tsolve.identity.repository.AccountHandoverRepository;
import vn.tsolve.identity.repository.UserDetailRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.UserDetailService;
import vn.tsolve.identity.service.UserStatusUpdateService;
import vn.tsolve.identity.service.impl.HandoverChoices.Choice;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class UserStatusUpdateServiceImpl implements UserStatusUpdateService {
    private final TenantScope scope;
    private final UserDetailRepository read;
    private final UserRoleUpdateRepository write;
    private final AccountHandoverRepository handovers;
    private final UserDetailService detail;
    private final AuditService audit;

    public UserStatusUpdateServiceImpl(
            TenantScope scope,
            UserDetailRepository read,
            UserRoleUpdateRepository write,
            AccountHandoverRepository handovers,
            UserDetailService detail,
            AuditService audit) {
        this.scope = scope;
        this.read = read;
        this.write = write;
        this.handovers = handovers;
        this.detail = detail;
        this.audit = audit;
    }

    @Override
    @Transactional
    public UserDetailResponse update(UUID userId, JsonNode body, TSolveUser caller) {
        scope.currentWorkspaceId();
        write.serializeUpdates();
        if (!write.lockTarget(userId)) {
            throw new NotFoundException("MSG04", Map.of());
        }
        UserAccountResponse target = read.account(userId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        if (body == null
                || !body.isObject()
                || !body.path("status").isTextual()
                || !(body.path("status").textValue().equals("ACTIVE")
                        || body.path("status").textValue().equals("DEACTIVATED"))) {
            throw malformed();
        }
        AccountStatus status = AccountStatus.valueOf(body.get("status").textValue());
        List<Choice> projects = choices(body.get("projectHandovers"), "projectId");
        List<Choice> spaces = choices(body.get("spaceHandovers"), "spaceId");
        if (status == AccountStatus.ACTIVE && (!projects.isEmpty() || !spaces.isEmpty())) {
            throw malformed();
        }
        if (status == AccountStatus.ACTIVE && target.deactivationReason() == DeactivationReason.REMOVED_FROM_JIRA) {
            throw new BusinessRuleException("MSG_NEW_IDENTITY_1", Map.of());
        }
        List<UUID> managedSpaceIds = List.of();
        if (status == AccountStatus.DEACTIVATED) {
            if (target.status() == AccountStatus.ACTIVE && target.roles().contains(Role.ADMIN)) {
                write.lockActiveAdmins();
                if (write.activeAdminCount() == 1) {
                    throw new BusinessRuleException("MSG56", Map.of());
                }
            }
            if (userId.equals(caller.id())) {
                throw new BusinessRuleException("MSG112", Map.of());
            }
            write.lockProjectMemberships(userId);
            List<ProjectOption> protectedProjects = read.protectedProjects(userId);
            if (!protectedProjects.isEmpty()) {
                String keys = protectedProjects.stream()
                        .map(option -> option.project().name())
                        .collect(java.util.stream.Collectors.joining(", "));
                throw new BusinessRuleException("MSG_NEW_IDENTITY_2", Map.of("project_names", keys));
            }
            var recipientIds = new HashSet<UUID>();
            for (Choice choice : spaces) {
                UUID recipient = uuid(choice.recipientId());
                if (recipient != null) recipientIds.add(recipient);
            }
            write.lockRecipients(recipientIds);
            List<SpaceOption> allSpaces = read.spaceHandoverOptions(userId);
            managedSpaceIds =
                    allSpaces.stream().map(item -> item.space().spaceId()).toList();
            List<SpaceOption> affectedSpaces =
                    HandoverChoices.soleSpaces(allSpaces, write.soleManagedSpaces(userId, managedSpaceIds));
            if (affectedSpaces.stream().anyMatch(option -> option.recipients().isEmpty())) {
                throw new BusinessRuleException("MSG118", Map.of());
            }
            if (!projects.isEmpty() || !matchesSpaces(affectedSpaces, spaces)) {
                throw new FieldMessageCodeException(
                        HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "Hand Over Responsibilities"), null);
            }
        }
        if (status == target.status() && projects.isEmpty() && spaces.isEmpty()) {
            if (status == AccountStatus.DEACTIVATED && target.handoverOpen()) {
                handovers.closeCoveredSpaces(managedSpaceIds);
            }
            return detail.getDetail(userId, caller);
        }
        for (Choice choice : spaces) {
            write.transferSpace(UUID.fromString(choice.id()), UUID.fromString(choice.recipientId()));
        }
        if (status == AccountStatus.DEACTIVATED) write.removeSpaceAssignments(userId);
        if (!spaces.isEmpty()) handovers.closeCoveredSpaces(managedSpaceIds);
        if (status != target.status()) write.updateStatus(userId, status);
        Map<String, Object> history = new LinkedHashMap<>();
        history.put("statusBefore", target.status());
        history.put("statusAfter", status);
        history.put("projectHandovers", List.of());
        history.put(
                "spaceHandovers",
                spaces.stream()
                        .map(choice -> Map.of("spaceId", choice.id(), "recipientId", choice.recipientId()))
                        .toList());
        audit.record(AuditAction.ROLE_CHANGE, "USER", userId, history);
        return detail.getDetail(userId, caller);
    }

    private static FieldMessageCodeException malformed() {
        return new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), null);
    }
}
