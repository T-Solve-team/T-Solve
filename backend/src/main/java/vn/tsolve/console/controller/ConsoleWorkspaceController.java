package vn.tsolve.console.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.console.config.ConsoleAccess;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.service.WorkspaceLoadService;

@RestController
@Tag(name = "platform-console")
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class ConsoleWorkspaceController {

    private static final Set<String> STATUSES = Set.of("ACTIVE", "SUSPENDED");
    private static final Set<String> HEALTHS = Set.of("FAILING", "HEAVY", "NONE");
    private static final Set<String> DIRECTIONS = Set.of("asc", "desc");
    private static final int MAX_SEARCH_LENGTH = 100;

    private final WorkspaceLoadService service;

    public ConsoleWorkspaceController(WorkspaceLoadService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/console/workspaces")
    @Operation(operationId = "listWorkspaceLoad", summary = "Every Workspace with its load and health")
    @ApiResponse(responseCode = "400", description = "An unknown status, health or sort column, or a long search")
    @ApiResponse(responseCode = "403", description = "Not an Operator session")
    @PreAuthorize(ConsoleAccess.OPERATOR)
    public ResponseEntity<WorkspaceLoadList> listWorkspaceLoad(
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false) List<String> health,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort) {
        List<String> statuses = status == null ? List.of() : status;
        List<String> healths = health == null ? List.of() : health;
        require(statuses.stream().allMatch(STATUSES::contains), "status");
        require(healths.stream().allMatch(HEALTHS::contains), "health");
        require(q == null || q.length() <= MAX_SEARCH_LENGTH, "q");
        require(sort == null || sortable(sort), "sort");
        return ResponseEntity.ok(service.list(statuses, healths, q, sort));
    }

    private static boolean sortable(String sort) {
        String[] parts = sort.split(",", -1);
        return parts.length <= 2
                && WorkspaceLoadService.SORT_COLUMNS.containsKey(parts[0])
                && (parts.length == 1 || DIRECTIONS.contains(parts[1]));
    }

    private static void require(boolean valid, String field) {
        if (!valid) {
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), field);
        }
    }
}
