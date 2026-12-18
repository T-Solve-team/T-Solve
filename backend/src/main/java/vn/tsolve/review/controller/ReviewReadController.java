package vn.tsolve.review.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PagedModel;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.review.service.ReviewWorkspaceAccess;
import vn.tsolve.review.service.SuggestionWrongMarks;
import vn.tsolve.ticket.dto.TicketReviewView.Detail;
import vn.tsolve.ticket.dto.TicketReviewView.ExpiredItem;
import vn.tsolve.ticket.dto.TicketReviewView.HistoryFilter;
import vn.tsolve.ticket.dto.TicketReviewView.HistoryItem;
import vn.tsolve.ticket.dto.TicketReviewView.NeedsUpdateAssignee;
import vn.tsolve.ticket.dto.TicketReviewView.NeedsUpdateItem;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;
import vn.tsolve.ticket.dto.TicketReviewView.QueueItem;
import vn.tsolve.ticket.service.TicketReviewReadService;

@RestController
@RequestMapping("/api/v1")
public class ReviewReadController {

    private final TicketReviewReadService reads;
    private final Optional<ReviewWorkspaceAccess> workspaceAccess;
    private final Optional<NeedsUpdateThresholds> needsUpdateThresholds;
    private final Optional<NeedsUpdateDefaults> needsUpdateDefaults;
    private final Optional<SuggestionWrongMarks> suggestionWrongMarks;

    public ReviewReadController(TicketReviewReadService reads, Optional<ReviewWorkspaceAccess> workspaceAccess) {
        this(reads, workspaceAccess, Optional.empty(), Optional.empty(), Optional.empty());
    }

    @Autowired
    public ReviewReadController(
            TicketReviewReadService reads,
            Optional<ReviewWorkspaceAccess> workspaceAccess,
            Optional<NeedsUpdateThresholds> needsUpdateThresholds,
            Optional<NeedsUpdateDefaults> needsUpdateDefaults,
            Optional<SuggestionWrongMarks> suggestionWrongMarks) {
        this.reads = reads;
        this.workspaceAccess = workspaceAccess;
        this.needsUpdateThresholds = needsUpdateThresholds;
        this.needsUpdateDefaults = needsUpdateDefaults;
        this.suggestionWrongMarks = suggestionWrongMarks;
    }

    @GetMapping("/review-queue")
    @Operation(operationId = "getReviewQueue")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public PagedModel<QueueItem> queue(
            @AuthenticationPrincipal TSolveUser actor,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam MultiValueMap<String, String> parameters) {
        return new PagedModel<>(reads.queue(
                projects(actor), departmentId, PageRequest.of(page, size), parameters.getOrDefault("sort", List.of())));
    }

    @GetMapping("/review-queue/ticket-ids")
    @Operation(operationId = "getReviewQueueTicketIds")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public TicketIdList eligibleIds(
            @AuthenticationPrincipal TSolveUser actor, @RequestParam(required = false) UUID departmentId) {
        return new TicketIdList(reads.eligibleIds(projects(actor), departmentId));
    }

    @GetMapping("/expired-tickets")
    @Operation(operationId = "getExpiredTickets", summary = "List expired tickets of managed Projects")
    @ApiResponse(responseCode = "400")
    @ApiResponse(responseCode = "403")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public PagedModel<ExpiredItem> expired(
            @AuthenticationPrincipal TSolveUser actor,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> parameters) {
        return new PagedModel<>(
                reads.expired(projects(actor), departmentId, page, size, parameters.getOrDefault("sort", List.of())));
    }

    @GetMapping("/expired-tickets/ticket-ids")
    @Operation(operationId = "getExpiredTicketIds", summary = "List every eligible expired ticket id")
    @ApiResponse(responseCode = "403")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public TicketIdList expiredIds(
            @AuthenticationPrincipal TSolveUser actor, @RequestParam(required = false) UUID departmentId) {
        return new TicketIdList(reads.expiredIds(projects(actor), departmentId));
    }

    @GetMapping("/needs-update-tickets")
    @Operation(operationId = "listNeedsUpdateTickets", summary = "List Needs update tickets of managed Projects")
    @ApiResponse(responseCode = "400")
    @ApiResponse(responseCode = "403")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public PagedModel<NeedsUpdateItem> needsUpdate(
            @AuthenticationPrincipal TSolveUser actor,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> parameters) {
        return new PagedModel<>(reads.needsUpdate(
                projects(actor),
                departmentId,
                page,
                size,
                parameters.getOrDefault("sort", List.of()),
                this::wrongDaysForProject,
                this::wrongMarkCount));
    }

    @GetMapping("/needs-update-tickets/{ticketId}/assignees")
    @Operation(
            operationId = "listNeedsUpdateAssignees",
            summary = "List accounts eligible to be assigned the update of a Needs update ticket")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @ApiResponse(responseCode = "409")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public List<NeedsUpdateAssignee> needsUpdateAssignees(
            @AuthenticationPrincipal TSolveUser actor, @PathVariable UUID ticketId) {
        return reads.needsUpdateAssignees(managedProjects(actor), ticketId);
    }

    @GetMapping("/review-history")
    @Operation(operationId = "getReviewHistory")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public PagedModel<HistoryItem> history(
            @AuthenticationPrincipal TSolveUser actor,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) String decision,
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> parameters) {
        var filter = new HistoryFilter(
                departmentId, decision, dateFrom, dateTo, page, size, parameters.getOrDefault("sort", List.of()));
        return new PagedModel<>(reads.history(projects(actor), filter));
    }

    @GetMapping("/tickets/{ticketId}")
    @Operation(operationId = "getReviewTicketDetail")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @PreAuthorize("hasAnyRole('" + Roles.TICKET_RESOLVER + "', '" + Roles.PROJECT_MANAGER + "')")
    public Detail detail(@AuthenticationPrincipal TSolveUser actor, @PathVariable UUID ticketId) {
        var projects = projects(actor);
        return reads.detail(projects, actor.id(), actor.roles().contains(Role.PROJECT_MANAGER), ticketId);
    }

    private Map<UUID, ProjectAccess> projects(TSolveUser actor) {
        if (actor == null) {
            throw new AccessDeniedException("Workspace Account required");
        }
        return workspaceAccess
                .flatMap(access -> access.readableProjects(actor.id()))
                .orElseThrow(() -> new AccessDeniedException("Verified Workspace access required"));
    }

    private Set<UUID> managedProjects(TSolveUser actor) {
        if (actor == null) {
            throw new AccessDeniedException("Workspace Account required");
        }
        return workspaceAccess
                .flatMap(access -> access.managedProjectIds(actor.id()))
                .orElseThrow(() -> new AccessDeniedException("Verified Workspace access required"));
    }

    private int wrongDaysForProject(UUID projectId) {
        int fallback =
                needsUpdateDefaults.map(NeedsUpdateDefaults::wrongDays).orElse(NeedsUpdateDefaults.DEFAULT_WRONG_DAYS);
        return needsUpdateThresholds
                .map(thresholds -> thresholds.of(projectId))
                .flatMap(thresholds -> thresholds == null ? Optional.empty() : thresholds.wrongDays())
                .orElse(fallback);
    }

    private int wrongMarkCount(UUID ticketId, Instant since) {
        return suggestionWrongMarks
                .map(marks -> marks.distinctResolvers(ticketId, since))
                .map(Set::size)
                .orElse(0);
    }

    public record TicketIdList(List<UUID> ticketIds) {}
}
