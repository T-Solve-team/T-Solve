package vn.tsolve.wiki.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.wiki.dto.ChooseWikiConfluencePagesRequest;
import vn.tsolve.wiki.dto.LinkWikiConfluenceRequest;
import vn.tsolve.wiki.dto.ReplaceWikiConfluenceCredentialRequest;
import vn.tsolve.wiki.dto.WikiConfluenceLink;
import vn.tsolve.wiki.dto.WikiConfluencePages;
import vn.tsolve.wiki.service.WikiConfluenceService;

@RestController
@RequestMapping("/api/v1/wiki/spaces/{spaceId}")
@Tag(name = "wiki")
public class WikiConfluenceController {
    private final WikiConfluenceService service;

    public WikiConfluenceController(WikiConfluenceService service) {
        this.service = service;
    }

    @PutMapping("/confluence-link")
    @Operation(operationId = "linkWikiSpaceToConfluence", summary = "Link an empty managed Space to Confluence")
    @ApiResponse(responseCode = "400", description = "MSG01 or MSG02 on a field")
    @ApiResponse(responseCode = "403", description = "MSG08: not the Space's Knowledge Manager")
    @ApiResponse(responseCode = "404", description = "MSG04: Space not found")
    @ApiResponse(responseCode = "409", description = "MSG06: Space not empty or already linked")
    @ApiResponse(responseCode = "502", description = "MSG50: Confluence refused or did not answer")
    @PreAuthorize("hasRole('" + Roles.KNOWLEDGE_MANAGER + "')")
    public ResponseEntity<WikiConfluenceLink> link(
            @AuthenticationPrincipal TSolveUser user,
            @PathVariable UUID spaceId,
            @Valid @RequestBody LinkWikiConfluenceRequest request) {
        return ResponseEntity.ok(service.link(user.id(), spaceId, request));
    }

    @PutMapping("/confluence-link/credential")
    @Operation(operationId = "replaceWikiConfluenceCredential", summary = "Replace the Confluence email and token")
    @ApiResponse(responseCode = "400", description = "MSG01 or MSG02 on a field")
    @ApiResponse(responseCode = "403", description = "MSG08: not the Space's Knowledge Manager")
    @ApiResponse(responseCode = "404", description = "MSG04: Space not found or not linked")
    @ApiResponse(responseCode = "502", description = "MSG50: Confluence refused or did not answer")
    @PreAuthorize("hasRole('" + Roles.KNOWLEDGE_MANAGER + "')")
    public ResponseEntity<WikiConfluenceLink> replaceCredential(
            @AuthenticationPrincipal TSolveUser user,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ReplaceWikiConfluenceCredentialRequest request) {
        return ResponseEntity.ok(service.replaceCredential(user.id(), spaceId, request));
    }

    @DeleteMapping("/confluence-link")
    @Operation(operationId = "unlinkWikiSpaceFromConfluence", summary = "Unlink a Space and delete its pages")
    @ApiResponse(responseCode = "403", description = "MSG08: not the Space's Knowledge Manager")
    @ApiResponse(responseCode = "404", description = "MSG04: Space not found or not linked")
    @PreAuthorize("hasRole('" + Roles.KNOWLEDGE_MANAGER + "')")
    public ResponseEntity<Void> unlink(@AuthenticationPrincipal TSolveUser user, @PathVariable UUID spaceId) {
        service.unlink(user.id(), spaceId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/confluence-pages")
    @Operation(operationId = "listWikiConfluencePages", summary = "Read the Confluence page tree and the selection")
    @ApiResponse(responseCode = "403", description = "MSG08: not the Space's Knowledge Manager")
    @ApiResponse(responseCode = "404", description = "MSG04: Space not found or not linked")
    @ApiResponse(responseCode = "502", description = "MSG50: Confluence refused or did not answer")
    @PreAuthorize("hasRole('" + Roles.KNOWLEDGE_MANAGER + "')")
    public ResponseEntity<WikiConfluencePages> listPages(
            @AuthenticationPrincipal TSolveUser user, @PathVariable UUID spaceId) {
        return ResponseEntity.ok(service.listPages(user.id(), spaceId));
    }

    @PutMapping("/confluence-pages")
    @Operation(operationId = "chooseWikiConfluencePages", summary = "Save the pages to synchronise and queue a run")
    @ApiResponse(responseCode = "400", description = "MSG01 or MSG02 on a field; MSG01 when nothing is selected")
    @ApiResponse(responseCode = "403", description = "MSG08: not the Space's Knowledge Manager")
    @ApiResponse(responseCode = "404", description = "MSG04: Space not found or not linked")
    @PreAuthorize("hasRole('" + Roles.KNOWLEDGE_MANAGER + "')")
    public ResponseEntity<Void> choosePages(
            @AuthenticationPrincipal TSolveUser user,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ChooseWikiConfluencePagesRequest request) {
        service.choosePages(user.id(), spaceId, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/confluence-sync")
    @Operation(operationId = "syncWikiSpaceFromConfluence", summary = "Queue one synchronisation of a linked Space")
    @ApiResponse(responseCode = "403", description = "MSG08: not the Space's Knowledge Manager")
    @ApiResponse(responseCode = "404", description = "MSG04: Space not found or not linked")
    @ApiResponse(responseCode = "409", description = "MSG06: no page selection saved yet")
    @PreAuthorize("hasRole('" + Roles.KNOWLEDGE_MANAGER + "')")
    public ResponseEntity<Void> sync(@AuthenticationPrincipal TSolveUser user, @PathVariable UUID spaceId) {
        service.requestSync(user.id(), spaceId);
        return ResponseEntity.accepted().build();
    }
}
