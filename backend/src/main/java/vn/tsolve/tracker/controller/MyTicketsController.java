package vn.tsolve.tracker.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.tracker.dto.ChangeMyTicketStatusRequest;
import vn.tsolve.tracker.dto.ChangedMyTicketStatus;
import vn.tsolve.tracker.dto.MyTicketFilters;
import vn.tsolve.tracker.dto.MyTicketTransition;
import vn.tsolve.tracker.dto.MyTicketsResponse;
import vn.tsolve.tracker.dto.ValidMyTicketStatusIds;
import vn.tsolve.tracker.service.MyTicketsService;

@RestController
@RequestMapping("/api/v1/my-tickets")
@Tag(name = "my-tickets")
public class MyTicketsController {

    static final String RESOLVER_OR_MANAGER =
            "hasAnyRole('" + Roles.TICKET_RESOLVER + "', '" + Roles.PROJECT_MANAGER + "')";

    private final MyTicketsService service;

    public MyTicketsController(MyTicketsService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(RESOLVER_OR_MANAGER)
    @Operation(operationId = "listMyTickets", summary = "Lists the Jira issues assigned to the caller")
    @ApiResponse(responseCode = "400", description = "MSG06: invalid filters or page token")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "503", description = "MSG06: Jira unavailable")
    public MyTicketsResponse listMyTickets(
            @RequestParam(defaultValue = "false") boolean includeDone,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(name = "statusId", required = false) @ValidMyTicketStatusIds List<String> statusIds,
            @RequestParam(required = false) @Pattern(regexp = "^[\\x21-\\x7E]{1,2000}$") String pageToken,
            @AuthenticationPrincipal TSolveUser user) {
        return service.list(user, includeDone, projectId, statusIds == null ? List.of() : statusIds, pageToken);
    }

    @GetMapping("/filters")
    @PreAuthorize(RESOLVER_OR_MANAGER)
    @Operation(operationId = "listMyTicketFilters", summary = "Lists own Projects and their Jira statuses")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "503", description = "MSG06: Jira unavailable")
    public MyTicketFilters listMyTicketFilters(@AuthenticationPrincipal TSolveUser user) {
        return service.filters(user);
    }

    @GetMapping("/{issueKey}/transitions")
    @PreAuthorize(RESOLVER_OR_MANAGER)
    @Operation(operationId = "listMyTicketTransitions", summary = "Lists the statuses the Jira workflow allows now")
    @ApiResponse(responseCode = "400", description = "MSG06: invalid issueKey")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08: not an issue of an own Project")
    @ApiResponse(responseCode = "409", description = "MSG_NEW_MT_4: not assigned to the caller")
    @ApiResponse(responseCode = "503", description = "MSG06: Jira unavailable")
    public List<MyTicketTransition> listMyTicketTransitions(
            @PathVariable @Size(max = 50) @Pattern(regexp = IssueAssistResolverController.ISSUE_KEY_PATTERN)
                    String issueKey,
            @AuthenticationPrincipal TSolveUser user) {
        return service.transitions(user, issueKey);
    }

    @PostMapping(path = "/{issueKey}/transitions", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize(RESOLVER_OR_MANAGER)
    @Operation(operationId = "changeMyTicketStatus", summary = "Moves an issue assigned to the caller in Jira")
    @ApiResponse(responseCode = "400", description = "MSG01: missing transitionId; MSG06: invalid issueKey")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08: not an issue of an own Project")
    @ApiResponse(responseCode = "409", description = "MSG_NEW_MT_3, MSG_NEW_MT_4 or MSG_NEW_MT_5")
    @ApiResponse(responseCode = "503", description = "MSG06: Jira unavailable")
    public ChangedMyTicketStatus changeMyTicketStatus(
            @PathVariable @Size(max = 50) @Pattern(regexp = IssueAssistResolverController.ISSUE_KEY_PATTERN)
                    String issueKey,
            @Valid @RequestBody ChangeMyTicketStatusRequest request,
            @AuthenticationPrincipal TSolveUser user) {
        return service.changeStatus(user, issueKey, request.transitionId());
    }
}
