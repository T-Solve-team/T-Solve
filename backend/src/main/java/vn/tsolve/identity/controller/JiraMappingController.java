package vn.tsolve.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.ReplaceJiraMappingRequest;
import vn.tsolve.identity.service.JiraMappingService;

@RestController
@Tag(name = "identity")
@RequestMapping("/api/v1/identity/jira-mapping")
public class JiraMappingController {
    private final JiraMappingService service;
    private final ObjectMapper mapper;

    public JiraMappingController(JiraMappingService service, ObjectMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(operationId = "getJiraMapping", summary = "Read the Workspace's stored Jira mapping")
    @ApiResponse(responseCode = "403", description = "Admin role required")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<JiraMappingResponse> getMapping() {
        return ResponseEntity.ok(service.getMapping());
    }

    @GetMapping("/options")
    @Operation(operationId = "getJiraMappingOptions", summary = "Read the Workspace's Jira mapping options")
    @ApiResponse(responseCode = "401", description = "Sign-in required (MSG07)")
    @ApiResponse(responseCode = "403", description = "Admin role required (MSG08)")
    @ApiResponse(responseCode = "503", description = "Jira mapping options are unavailable (MSG06)")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<JiraMappingOptionsResponse> getOptions() {
        return ResponseEntity.ok(service.getOptions());
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "updateJiraMapping",
            summary = "Replace the Workspace's stored Jira mapping",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content = @Content(schema = @Schema(implementation = JiraMappingResponse.class))))
    @ApiResponse(responseCode = "400", description = "Invalid Jira mapping")
    @ApiResponse(responseCode = "403", description = "Admin role and CSRF token required")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<JiraMappingResponse> updateMapping(@RequestBody(required = false) String request) {
        return ResponseEntity.ok(service.replaceMapping(ReplaceJiraMappingRequest.parse(request, mapper)));
    }
}
