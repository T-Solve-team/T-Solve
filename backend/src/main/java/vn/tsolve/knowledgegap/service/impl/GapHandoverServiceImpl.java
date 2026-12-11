package vn.tsolve.knowledgegap.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.event.KnowledgeGapAssignedEvent;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapHandoverService;

@Service
public class GapHandoverServiceImpl implements GapHandoverService {

    private static final Logger log = LoggerFactory.getLogger(GapHandoverServiceImpl.class);
    private static final Comparator<String> NAME_ORDER =
            Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));

    private final KnowledgeGapTopicRepository topics;
    private final ProjectMembershipLookup membershipLookup;
    private final AccountDirectory accountDirectory;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public GapHandoverServiceImpl(
            KnowledgeGapTopicRepository topics,
            ProjectMembershipLookup membershipLookup,
            AccountDirectory accountDirectory,
            ApplicationEventPublisher events,
            ObjectProvider<Clock> clock) {
        this.topics = topics;
        this.membershipLookup = membershipLookup;
        this.accountDirectory = accountDirectory;
        this.events = events;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    @Override
    @Transactional
    public void handOver(ProjectHandedOver event) {
        if (event == null) {
            return;
        }
        Set<UUID> recipientIds = event.recipientAccountIds();
        if (recipientIds == null || recipientIds.isEmpty()) {
            log.warn("Knowledge gap hand-over skipped: no recipient for project {}", event.projectId());
            return;
        }
        if (event.projectId() == null) {
            log.warn("Knowledge gap hand-over skipped: department not found for project {}", event.projectId());
            return;
        }

        Map<UUID, DirectoryAccount> accounts = accountDirectory.findByIds(recipientIds);
        Map<UUID, DirectoryAccount> safeAccounts = accounts != null ? accounts : Map.of();
        List<UUID> orderedRecipients = sortRecipients(recipientIds, safeAccounts);
        UUID newAssigneeId = orderedRecipients.getFirst();

        Optional<ProjectMembership> projectMembership = findProjectMembership(event.projectId(), orderedRecipients);
        if (projectMembership.isEmpty()) {
            log.warn("Knowledge gap hand-over skipped: department not found for project {}", event.projectId());
            return;
        }

        UUID previousAccountId = event.previousAccountId();
        if (previousAccountId == null || previousAccountId.equals(newAssigneeId)) {
            return;
        }

        UUID departmentId = projectMembership.get().departmentId();
        if (stillManagesAnotherProjectInDepartment(previousAccountId, departmentId, event.projectId())) {
            return;
        }

        List<KnowledgeGapTopic> openTopics = topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(
                departmentId, previousAccountId, GapStatus.OPEN);
        if (openTopics.isEmpty()) {
            return;
        }

        Instant movedAt = event.time() != null ? event.time() : Instant.now(clock);
        String eventKey = "handover:" + previousAccountId + ":" + movedAt;
        String departmentName = resolveDepartmentName(projectMembership.get(), event);

        for (KnowledgeGapTopic topic : openTopics) {
            topic.moveAssignee(newAssigneeId, movedAt);
            topics.save(topic);
            events.publishEvent(new KnowledgeGapAssignedEvent(
                    topic.getId(), newAssigneeId, topic.getTitle(), departmentName, topic.getDueDate(), eventKey));
        }
    }

    private static List<UUID> sortRecipients(Set<UUID> recipientIds, Map<UUID, DirectoryAccount> accounts) {
        return recipientIds.stream()
                .sorted(Comparator.comparing((UUID id) -> sortKey(accounts.get(id)), NAME_ORDER)
                        .thenComparing(UUID::compareTo))
                .toList();
    }

    private static String sortKey(DirectoryAccount account) {
        if (account == null) {
            return null;
        }
        if (account.fullName() != null && !account.fullName().isBlank()) {
            return account.fullName().trim();
        }
        if (account.email() != null && !account.email().isBlank()) {
            return account.email().trim();
        }
        return null;
    }

    private Optional<ProjectMembership> findProjectMembership(UUID projectId, List<UUID> orderedRecipients) {
        for (UUID recipientId : orderedRecipients) {
            List<ProjectMembership> memberships = membershipLookup.findProjects(recipientId);
            if (memberships == null) {
                continue;
            }
            for (ProjectMembership membership : memberships) {
                if (projectId.equals(membership.projectId()) && membership.departmentId() != null) {
                    return Optional.of(membership);
                }
            }
        }
        return Optional.empty();
    }

    private boolean stillManagesAnotherProjectInDepartment(UUID previousAccountId, UUID departmentId, UUID projectId) {
        List<ProjectMembership> memberships = membershipLookup.findProjects(previousAccountId);
        if (memberships == null) {
            return false;
        }
        for (ProjectMembership membership : memberships) {
            if (membership.roleInProject() == ProjectRole.PROJECT_MANAGER
                    && departmentId.equals(membership.departmentId())
                    && !projectId.equals(membership.projectId())) {
                return true;
            }
        }
        return false;
    }

    private static String resolveDepartmentName(ProjectMembership membership, ProjectHandedOver event) {
        if (membership.departmentName() != null && !membership.departmentName().isBlank()) {
            return membership.departmentName();
        }
        if (event.departmentName() != null && !event.departmentName().isBlank()) {
            return event.departmentName();
        }
        return null;
    }
}
