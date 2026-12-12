package vn.tsolve.triage.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.triage.dto.SuggestionAccuracy;
import vn.tsolve.triage.service.SuggestionAccuracyService;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/suggestion-accuracy")
@Tag(name = "triage")
public class SuggestionAccuracyController {

    private final SuggestionAccuracyService accuracy;

    public SuggestionAccuracyController(SuggestionAccuracyService accuracy) {
        this.accuracy = accuracy;
    }

    @GetMapping
    @PreAuthorize(SuggestionResultController.PROJECT_MANAGER)
    @Operation(operationId = "getSuggestionAccuracy", summary = "Gets suggestion accuracy by confidence threshold")
    @ApiResponse(responseCode = "400", description = "MSG06")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    public ResponseEntity<SuggestionAccuracy> getSuggestionAccuracy(@PathVariable UUID projectId, Authentication user) {
        return ResponseEntity.ok(accuracy.getSuggestionAccuracy(user.getName(), projectId));
    }
}
