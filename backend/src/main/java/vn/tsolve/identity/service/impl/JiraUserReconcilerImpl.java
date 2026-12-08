package vn.tsolve.identity.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkippedUser;
import vn.tsolve.identity.dto.JiraUserSnapshot.User;
import vn.tsolve.identity.jiralink.JiraAccountLink;
import vn.tsolve.identity.jiralink.JiraAccountLinkRepository;
import vn.tsolve.identity.repository.AccountHandoverRepository;
import vn.tsolve.identity.repository.JiraMappingRepository;
import vn.tsolve.identity.repository.JiraUserSyncRepository;
import vn.tsolve.identity.repository.JiraUserSyncRepository.AccountState;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.service.JiraUserReconciler;
import vn.tsolve.identity.service.ProjectHandoverService;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class JiraUserReconcilerImpl implements JiraUserReconciler {
    private static final String LAST_ADMIN_WARNING = "LAST_ADMIN_REMOVED_FROM_JIRA";
    private static final String MANAGER = "PROJECT_MANAGER";
    private static final String MEMBER = "MEMBER";

    private final TenantScope scope;
    private final JiraUserSyncRepository repository;
    private final UserRoleUpdateRepository updates;
    private final AccountHandoverRepository handovers;
    private final JiraMappingRepository mappings;
    private final JiraAccountLinkRepository links;
    private final WorkspaceEmailRegistry registry;
    private final Optional<JiraSyncAuditLog> audit;
    private final IdentityClock clock;
    private final ProjectHandoverService projectHandovers;

    public JiraUserReconcilerImpl(
            TenantScope scope,
            JiraUserSyncRepository repository,
            UserRoleUpdateRepository updates,
            AccountHandoverRepository handovers,
            JiraMappingRepository mappings,
            JiraAccountLinkRepository links,
            WorkspaceEmailRegistry registry,
            Optional<JiraSyncAuditLog> audit,
            IdentityClock clock,
            ProjectHandoverService projectHandovers) {
        this.scope = scope;
        this.repository = repository;
        this.updates = updates;
        this.handovers = handovers;
        this.mappings = mappings;
        this.links = links;
        this.registry = registry;
        this.audit = audit;
        this.clock = clock;
        this.projectHandovers = projectHandovers;
    }

    @Override
    @Transactional
    public Result reconcile(JiraUserSnapshot snapshot) {
        return reconcile(UUID.randomUUID(), snapshot);
    }

    @Override
    @Transactional
    public Result reconcile(UUID runId, JiraUserSnapshot snapshot) {
        JiraSyncAuditLog auditLog = audit.orElseThrow(() -> new IllegalStateException("audit port missing"));
        UUID workspace = scope.currentWorkspaceId();
        updates.serializeUpdates();
        updates.lockActiveAdmins();
        repository.lockAccounts();
        List<UUID> activeProjects = snapshot.mapping().projectRoles().isEmpty()
                ? List.of()
                : repository.lockActiveProjects(snapshot.projects().stream()
                        .map(ActiveJiraProject::projectId)
                        .toList());

        List<AccountState> before = repository.accounts();
        var byEmail =
                before.stream().collect(Collectors.toMap(account -> normalize(account.email()), Function.identity()));
        var linkOwners = before.stream()
                .filter(account -> account.jiraAccountId() != null)
                .collect(Collectors.toMap(AccountState::jiraAccountId, AccountState::id));
        var emailCounts = snapshot.users().stream()
                .collect(Collectors.groupingBy(user -> normalize(user.email()), Collectors.counting()));

        List<SkippedUser> skipped = new ArrayList<>(snapshot.skippedUsers());
        List<User> eligible = new ArrayList<>();
        Set<UUID> present = new HashSet<>();
        Set<UUID> protectedLinks = new HashSet<>();
        // Accounts of conflicting users stay as they are for the whole run (AC-013.25).
        Set<UUID> untouched = new HashSet<>();
        for (User user : snapshot.users()) {
            String email = normalize(user.email());
            AccountState match = byEmail.get(email);
            UUID owner = linkOwners.get(user.accountId());
            if (match != null) {
                present.add(match.id());
            }
            if (emailCounts.get(email) > 1 || owner != null && (match == null || !owner.equals(match.id()))) {
                if (owner != null) {
                    present.add(owner);
                    protectedLinks.add(owner);
                    untouched.add(owner);
                }
                if (match != null) {
                    untouched.add(match.id());
                    if (match.jiraAccountId() != null) {
                        protectedLinks.add(match.id());
                    }
                }
                skipped.add(new SkippedUser(user.displayName(), SkipReason.IDENTITY_CONFLICT));
            } else {
                eligible.add(user);
            }
        }
        eligible.removeIf(user -> {
            AccountState match = byEmail.get(normalize(user.email()));
            if (match == null
                    || !untouched.contains(match.id())
                    || protectedLinks.contains(match.id()) && user.accountId().equals(match.jiraAccountId())) {
                return false;
            }
            // A second user must not change an Account left untouched by AC-013.25 or replace its link. Report it
            // per AC-001.79.
            skipped.add(new SkippedUser(user.displayName(), SkipReason.IDENTITY_CONFLICT));
            return true;
        });

        Map<String, Set<UUID>> departments = mappedDepartments(snapshot);
        Map<String, UUID> synchronizedAccounts = new HashMap<>();
        for (User user : eligible) {
            String email = normalize(user.email());
            applyUser(
                            workspace,
                            user,
                            email,
                            byEmail.get(email),
                            departments.getOrDefault(user.accountId(), Set.of()),
                            skipped)
                    .ifPresent(id -> synchronizedAccounts.put(user.accountId(), id));
        }

        reconcileMemberships(snapshot, before, activeProjects, synchronizedAccounts, untouched);
        repository.deriveProjectRoles();
        Set<UUID> warned = deactivateMissing(before, present);
        List<AccountState> after = repository.accounts();
        projectHandovers.stage(runId, before, after);
        return auditChanges(auditLog, before, after, Set.copyOf(synchronizedAccounts.values()), warned, skipped);
    }

    private Optional<UUID> applyUser(
            UUID workspace,
            User user,
            String email,
            AccountState previous,
            Set<UUID> departments,
            List<SkippedUser> skipped) {
        UUID id = previous == null ? UUID.randomUUID() : previous.id();
        Runnable release = null;
        if (previous == null) {
            if (!registry.claim(workspace, email)) {
                skipped.add(new SkippedUser(user.displayName(), SkipReason.OTHER_WORKSPACE));
                return Optional.empty();
            }
            release = compensateOnRollback(workspace, email);
            repository.insertAccount(id, email);
        }

        if ((previous == null || !user.accountId().equals(previous.jiraAccountId()))
                && !links.replaceForSync(new JiraAccountLink(user.accountId(), id, clock.now()))) {
            if (release != null) {
                repository.discardUnlinkedAccount(id);
                release.run();
            }
            skipped.add(new SkippedUser(user.displayName(), SkipReason.IDENTITY_CONFLICT));
            return Optional.empty();
        }

        String name = user.displayName();
        int length = name.codePointCount(0, name.length());
        if (length > Account.FULL_NAME_MAX) {
            name = name.substring(0, name.offsetByCodePoints(0, Account.FULL_NAME_MAX));
        }
        UUID department = departments.size() == 1 ? departments.iterator().next() : null;
        boolean conflict = departments.size() > 1;
        if (previous == null
                || previous.source() != AccountSource.JIRA
                || !Objects.equals(previous.fullName(), name)
                || !Objects.equals(previous.departmentId(), department)
                || previous.departmentConflict() != conflict
                || previous.reason() == DeactivationReason.REMOVED_FROM_JIRA) {
            repository.updateJiraFields(id, name, department, conflict);
            if (previous != null && previous.reason() == DeactivationReason.REMOVED_FROM_JIRA) {
                handovers.closeForAccount(id);
            }
        }
        return Optional.of(id);
    }

    private Runnable compensateOnRollback(UUID workspace, String email) {
        AtomicBoolean released = new AtomicBoolean();
        Runnable release = () -> {
            if (released.compareAndSet(false, true)) {
                registry.release(workspace, email);
            }
        };
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    release.run();
                }
            }
        });
        return release;
    }

    private Map<String, Set<UUID>> mappedDepartments(JiraUserSnapshot snapshot) {
        var groups = snapshot.mapping().groups();
        var active = mappings.lockActiveDepartments(
                groups.stream().map(group -> group.department().departmentId()).collect(Collectors.toSet()));
        Map<String, Set<UUID>> departments = new HashMap<>();
        for (var group : groups) {
            UUID department = group.department().departmentId();
            if (active.containsKey(department)) {
                for (String trackerId : snapshot.groupMembers().getOrDefault(group.jiraGroupId(), Set.of())) {
                    departments
                            .computeIfAbsent(trackerId, ignored -> new HashSet<>())
                            .add(department);
                }
            }
        }
        return departments;
    }

    private void reconcileMemberships(
            JiraUserSnapshot snapshot,
            List<AccountState> before,
            List<UUID> projects,
            Map<String, UUID> synchronizedAccounts,
            Set<UUID> untouched) {
        if (projects.isEmpty()) {
            return;
        }
        Map<UUID, Map<UUID, String>> current = new HashMap<>();
        for (AccountState account : before) {
            account.memberships()
                    .forEach((project, role) -> current.computeIfAbsent(project, ignored -> new HashMap<>())
                            .put(account.id(), role));
        }
        for (UUID project : projects) {
            Map<UUID, String> desired = new HashMap<>();
            var actors = snapshot.projectRoleMembers().getOrDefault(project, Map.of());
            for (var mapping : snapshot.mapping().projectRoles()) {
                String role = mapping.projectRole() == ProjectRole.PROJECT_MANAGER ? MANAGER : MEMBER;
                for (String actor : actors.getOrDefault(mapping.jiraRoleId(), Set.of())) {
                    UUID account = synchronizedAccounts.get(actor);
                    if (account != null) {
                        desired.merge(
                                account, role, (existing, incoming) -> MANAGER.equals(existing) ? existing : incoming);
                    }
                }
            }
            Map<UUID, String> existing = current.getOrDefault(project, Map.of());
            untouched.forEach(account -> {
                String kept = existing.get(account);
                if (kept != null) {
                    desired.put(account, kept);
                }
            });
            repository.replaceMemberships(project, existing, desired);
        }
    }

    private Set<UUID> deactivateMissing(List<AccountState> before, Set<UUID> present) {
        long activeAdmins = updates.activeAdminCount();
        Set<UUID> warned = new HashSet<>();
        List<UUID> removed = new ArrayList<>();
        List<UUID> removedManagers = new ArrayList<>();
        for (AccountState account : before) {
            if (account.source() != AccountSource.JIRA
                    || account.status() != AccountStatus.ACTIVE
                    || present.contains(account.id())) {
                continue;
            }
            if (account.roles().contains(Role.ADMIN)) {
                if (activeAdmins == 1) {
                    warned.add(account.id());
                    continue;
                }
                activeAdmins--;
            }
            removed.add(account.id());
            if (account.roles().contains(Role.KNOWLEDGE_MANAGER)) {
                removedManagers.add(account.id());
            }
        }
        Set<UUID> spaces = new HashSet<>(handovers.pendingSpaceIds());
        spaces.addAll(handovers.managedSpaceIds(removedManagers));
        updates.lockSpaces(spaces);
        // Evaluate coverage after every removal in the run, including managers of the same Space.
        removed.forEach(repository::deactivate);
        handovers.openForRemovedManagers(removedManagers, spaces);
        handovers.closeCoveredSpaces(spaces);
        return warned;
    }

    private static Result auditChanges(
            JiraSyncAuditLog audit,
            List<AccountState> before,
            List<AccountState> after,
            Set<UUID> synchronizedAccounts,
            Set<UUID> warned,
            List<SkippedUser> skipped) {
        var previousById = before.stream().collect(Collectors.toMap(AccountState::id, Function.identity()));
        int created = 0;
        int updated = 0;
        int deactivated = 0;
        int reactivated = 0;
        for (AccountState current : after) {
            AccountState previous = previousById.get(current.id());
            if (previous == null && !synchronizedAccounts.contains(current.id())) {
                continue;
            }
            Map<String, Object> details = new LinkedHashMap<>();
            if (!current.equals(previous)) {
                details.put("before", previous == null ? null : previous.auditValues());
                details.put("after", current.auditValues());
                if (previous == null) {
                    created++;
                } else if (previous.status() == current.status()) {
                    updated++;
                } else if (current.status() == AccountStatus.ACTIVE) {
                    reactivated++;
                } else {
                    deactivated++;
                }
            }
            if (warned.contains(current.id())) {
                details.put("warning", LAST_ADMIN_WARNING);
            }
            if (!details.isEmpty()) {
                audit.recordRoleChange(current.id(), details);
            }
        }
        return new Result(
                created,
                updated,
                deactivated,
                reactivated,
                skipped,
                warned.isEmpty() ? List.of() : List.of(LAST_ADMIN_WARNING));
    }

    private static String normalize(String email) {
        return email.toLowerCase(Locale.ROOT);
    }
}
