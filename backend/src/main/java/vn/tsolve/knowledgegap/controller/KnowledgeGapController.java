package vn.tsolve.knowledgegap.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapListQuery;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.dto.RenameKnowledgeGapRequest;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.KnowledgeGapCommandService;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

@RestController
@RequestMapping("/api/v1/knowledge-gaps")
@Tag(name = "knowledge-gap")
@PreAuthorize(
        "hasAnyRole('" + Roles.PROJECT_MANAGER + "','" + Roles.TICKET_RESOLVER + "','" + Roles.KNOWLEDGE_MANAGER + "')")
public class KnowledgeGapController {

    private static final String DEPARTMENT_ID_PATTERN =
            "^(none|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$";

    private final KnowledgeGapQueryService queryService;
    private final KnowledgeGapCommandService commandService;

    public KnowledgeGapController(KnowledgeGapQueryService queryService, KnowledgeGapCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    @GetMapping
    @Operation(
            operationId = "listKnowledgeGaps",
            summary = "Knowledge gaps the caller may see (knowledge-gap STORY-003, AC-003.2 to AC-003.4, AC-003.10).")
    @ApiResponse(responseCode = "400", description = "MSG06")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    public ResponseEntity<PagedModel<KnowledgeGapResponse>> listKnowledgeGaps(
            @RequestParam(required = false)
                    @Parameter(
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"OPEN", "CLOSED", "ALL"},
                                            defaultValue = "OPEN"))
                    String status,
            @RequestParam(required = false) @Parameter(schema = @Schema(type = "boolean", defaultValue = "false"))
                    String assignedToMe,
            @RequestParam(required = false)
                    @Parameter(schema = @Schema(type = "string", pattern = DEPARTMENT_ID_PATTERN))
                    String departmentId,
            @RequestParam(required = false)
                    @Parameter(schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
                    Integer page,
            @RequestParam(required = false)
                    @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
                    Integer size,
            @AuthenticationPrincipal TSolveUser user) {
        GapListQuery query = GapListQuery.parse(status, assignedToMe, departmentId, page, size);
        return ResponseEntity.ok(new PagedModel<>(queryService.list(user, query)));
    }

    @GetMapping("/departments")
    @Operation(
            operationId = "listKnowledgeGapDepartments",
            summary = "Departments to filter the Knowledge gaps by (knowledge-gap AC-003.7).")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    public ResponseEntity<List<GapDepartmentResponse>> listKnowledgeGapDepartments(
            @AuthenticationPrincipal TSolveUser user) {
        return ResponseEntity.ok(queryService.departments(user));
    }

    @GetMapping("/assignees")
    @Operation(
            operationId = "searchKnowledgeGapAssignees",
            summary = "Active Accounts a Knowledge gap can be assigned to (knowledge-gap AC-004.4).")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    public ResponseEntity<List<AssigneeOption>> searchKnowledgeGapAssignees(
            @RequestParam(required = false) @Parameter(description = "Part of a name or email.") String q) {
        return ResponseEntity.ok(queryService.assignees(q));
    }

    @GetMapping("/{gapId}")
    @Operation(
            operationId = "getKnowledgeGap",
            summary = "One Knowledge gap with its examples and link (knowledge-gap AC-003.5, AC-003.9).")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "404", description = "MSG04")
    public ResponseEntity<KnowledgeGapDetailResponse> getKnowledgeGap(
            @PathVariable @Parameter(schema = @Schema(type = "string", format = "uuid")) String gapId,
            @AuthenticationPrincipal TSolveUser user) {
        return ResponseEntity.ok(queryService.detail(user, gapId));
    }

    @PutMapping("/{gapId}/assignment")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "','" + Roles.KNOWLEDGE_MANAGER + "')")
    @Operation(
            operationId = "assignKnowledgeGap",
            summary = "Assigns a Knowledge gap with a due date (knowledge-gap STORY-004).")
    @ApiResponse(responseCode = "400", description = "MSG01, MSG_NEW_KG_1 or MSG06")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "404", description = "MSG04")
    @ApiResponse(responseCode = "409", description = "MSG_NEW_KG_2")
    public ResponseEntity<KnowledgeGapDetailResponse> assignKnowledgeGap(
            @PathVariable @Parameter(schema = @Schema(type = "string", format = "uuid")) String gapId,
            @Valid @RequestBody AssignKnowledgeGapRequest request,
            @AuthenticationPrincipal TSolveUser user) {
        return ResponseEntity.ok(commandService.assign(user, gapId, request));
    }

    @PutMapping("/{gapId}/title")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "','" + Roles.KNOWLEDGE_MANAGER + "')")
    @Operation(operationId = "renameKnowledgeGap", summary = "Renames a Knowledge gap (knowledge-gap STORY-007).")
    @ApiResponse(responseCode = "400", description = "MSG01 or MSG02")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "404", description = "MSG04")
    public ResponseEntity<KnowledgeGapDetailResponse> renameKnowledgeGap(
            @PathVariable @Parameter(schema = @Schema(type = "string", format = "uuid")) String gapId,
            @Valid @RequestBody RenameKnowledgeGapRequest request,
            @AuthenticationPrincipal TSolveUser user) {
        return ResponseEntity.ok(commandService.rename(user, gapId, request));
    }

    @PostMapping("/{gapId}/close")
    @Operation(
            operationId = "closeKnowledgeGap",
            summary = "Closes a Knowledge gap by linking a Solution or a Wiki page (knowledge-gap STORY-005).")
    @ApiResponse(responseCode = "400", description = "MSG01 or MSG_NEW_KG_3")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "404", description = "MSG04")
    @ApiResponse(responseCode = "409", description = "MSG_NEW_KG_2")
    public ResponseEntity<KnowledgeGapDetailResponse> closeKnowledgeGap(
            @PathVariable @Parameter(schema = @Schema(type = "string", format = "uuid")) String gapId,
            @Valid @RequestBody CloseKnowledgeGapRequest request,
            @AuthenticationPrincipal TSolveUser user) {
        return ResponseEntity.ok(commandService.close(user, gapId, request));
    }
}
