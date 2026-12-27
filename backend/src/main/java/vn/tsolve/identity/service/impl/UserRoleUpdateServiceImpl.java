package vn.tsolve.identity.service.impl;

import static vn.tsolve.identity.service.impl.HandoverChoices.choices;
import static vn.tsolve.identity.service.impl.HandoverChoices.matchesSpaces;
import static vn.tsolve.identity.service.impl.HandoverChoices.uuid;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.UserAccountResponse;
import vn.tsolve.identity.dto.UserDetailResponse;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse.SpaceOption;
import vn.tsolve.identity.repository.UserDetailRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository.Space;
import vn.tsolve.identity.service.UserDetailService;
import vn.tsolve.identity.service.UserRoleUpdateService;
import vn.tsolve.identity.service.impl.HandoverChoices.Choice;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class UserRoleUpdateServiceImpl implements UserRoleUpdateService {
    private final TenantScope scope;
    private final UserDetailRepository read;
    private final UserRoleUpdateRepository write;
    private final UserDetailService detail;
    private final AuditService audit;

    public UserRoleUpdateServiceImpl(
            TenantScope scope,
            UserDetailRepository read,
            UserRoleUpdateRepository write,
            UserDetailService detail,
            AuditService audit) {
        this.scope = scope;
        this.read = read;
        this.write = write;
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
        if (body == null || !body.isObject()) {
            throw malformed();
        }
        Set<Role> roles = roles(body.path("roles"));
        for (Role derived : List.of(Role.PROJECT_MANAGER, Role.TICKET_RESOLVER)) {
            if (roles.contains(derived) != target.roles().contains(derived)) {
                throw required("roles", "Roles");
            }
        }
        List<UUID> previousDepartments = target.departments().stream()
                .map(DepartmentRefResponse::departmentId)
                .toList();
        boolean editDepartments = target.source() == AccountSource.T_SOLVE;
        List<UUID> departmentIds = previousDepartments;
        if (editDepartments || body.has("departmentIds")) {
            departmentIds = departmentIds(body.path("departmentIds"));
            boolean valid = editDepartments
                    ? write.areActiveDepartments(departmentIds)
                    : Set.copyOf(departmentIds).equals(Set.copyOf(previousDepartments));
            if (!valid) {
                throw required("departmentIds", "Department");
            }
        }
        List<Space> spaces = write.spaces();
        List<UUID> selected = selectedSpaces(body.path("spaceIds"), roles, spaces, userId);
        var lockIds = new LinkedHashSet<>(selected);
        spaces.stream()
                .filter(space -> space.managerIds().contains(userId))
                .map(Space::id)
                .forEach(lockIds::add);
        write.lockSpaces(List.copyOf(lockIds));
        // Re-read ownership after waiting for a competing writer of a requested Space.
        spaces = write.spaces();
        selectedSpaces(body.path("spaceIds"), roles, spaces, userId);
        for (Space space : spaces) {
            if (selected.contains(space.id())
                    && !space.managerIds().contains(userId)
                    && space.managerIds().size() >= 3) {
                throw new BusinessRuleException("MSG117", Map.of("space_name", space.name()), "spaceIds");
            }
        }
        if (target.roles().contains(Role.ADMIN) && !roles.contains(Role.ADMIN)) {
            write.lockActiveAdmins();
            if (target.status() == AccountStatus.ACTIVE && write.activeAdminCount() == 1) {
                throw conflict("MSG56", Map.of());
            }
            if (userId.equals(caller.id())) {
                throw conflict("MSG113", Map.of());
            }
        }
        List<Choice> projects = choices(body.get("projectHandovers"), "projectId");
        List<Choice> handoverSpaces = choices(body.get("spaceHandovers"), "spaceId");
        var recipientIds = new HashSet<UUID>();
        for (Choice choice : handoverSpaces) {
            UUID recipient = uuid(choice.recipientId());
            if (recipient != null) recipientIds.add(recipient);
        }
        write.lockRecipients(recipientIds);
        List<SpaceOption> options = read.spaceHandoverOptions(userId);
        List<UUID> candidates = options.stream()
                .map(item -> item.space().spaceId())
                .filter(id -> !selected.contains(id))
                .toList();
        List<SpaceOption> affectedSpaces =
                HandoverChoices.soleSpaces(options, write.soleManagedSpaces(userId, candidates));
        if (affectedSpaces.stream().anyMatch(item -> item.recipients().isEmpty())) {
            throw conflict("MSG118", Map.of());
        }
        if (!projects.isEmpty() || !matchesSpaces(affectedSpaces, handoverSpaces)) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "Hand Over Responsibilities"), null);
        }
        List<UUID> beforeSpaces =
                options.stream().map(item -> item.space().spaceId()).toList();
        for (Choice choice : handoverSpaces) {
            write.transferSpace(UUID.fromString(choice.id()), UUID.fromString(choice.recipientId()));
        }
        write.replaceAssignments(userId, roles, departmentIds, selected, editDepartments);
        Map<String, Object> history = new LinkedHashMap<>();
        history.put("before", assignments(target.roles(), previousDepartments, beforeSpaces));
        history.put("after", assignments(List.copyOf(roles), departmentIds, selected));
        history.put(
                "spaceHandovers",
                handoverSpaces.stream()
                        .map(choice -> Map.of("spaceId", choice.id(), "recipientId", choice.recipientId()))
                        .toList());
        history.put("projectHandovers", List.of());
        history.put("removedProjectIds", List.of());
        audit.record(AuditAction.ROLE_CHANGE, "USER", userId, history);
        return detail.getDetail(userId, caller);
    }

    private static Map<String, Object> assignments(List<Role> roles, List<UUID> departmentIds, List<UUID> spaces) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("roles", roles);
        result.put("departmentIds", departmentIds);
        result.put("spaceIds", spaces);
        return result;
    }

    private static Set<Role> roles(JsonNode node) {
        if (!node.isArray()) throw required("roles", "Roles");
        Set<Role> roles = EnumSet.of(Role.EMPLOYEE);
        for (JsonNode value : node) {
            try {
                if (!value.isTextual()) throw new IllegalArgumentException();
                roles.add(Role.valueOf(value.textValue()));
            } catch (IllegalArgumentException invalid) {
                throw required("roles", "Roles");
            }
        }
        return roles;
    }

    /** Each named once; whether they may be saved depends on the source of the Account (AC-007.13). */
    private static List<UUID> departmentIds(JsonNode node) {
        if (!node.isArray()) throw required("departmentIds", "Department");
        var ids = new LinkedHashSet<UUID>();
        for (JsonNode value : node) {
            UUID id = value.isTextual() ? uuid(value.textValue()) : null;
            if (id == null || !ids.add(id)) throw required("departmentIds", "Department");
        }
        return List.copyOf(ids);
    }

    private static List<UUID> selectedSpaces(JsonNode node, Set<Role> roles, List<Space> spaces, UUID userId) {
        if (!node.isArray()) throw required("spaceIds", "Spaces");
        List<UUID> selected = new ArrayList<>();
        for (JsonNode value : node) {
            UUID id = value.isTextual() ? uuid(value.textValue()) : null;
            Space space = spaces.stream()
                    .filter(item -> item.id().equals(id))
                    .findFirst()
                    .orElse(null);
            if (id == null
                    || space == null
                    || selected.contains(id)
                    || (!space.active() && !space.managerIds().contains(userId))) {
                throw required("spaceIds", "Spaces");
            }
            selected.add(id);
        }
        if (roles.contains(Role.KNOWLEDGE_MANAGER) == selected.isEmpty()) throw required("spaceIds", "Spaces");
        return selected;
    }

    private static FieldMessageCodeException malformed() {
        return new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), null);
    }

    private static FieldMessageCodeException required(String field, String label) {
        return new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", label), field);
    }

    private static BusinessRuleException conflict(String code, Map<String, ?> params) {
        return new BusinessRuleException(code, params);
    }
}
