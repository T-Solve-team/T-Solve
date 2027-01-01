package vn.tsolve.console.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.console.config.ConsoleAccess;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.dto.SignupApproveRequest;
import vn.tsolve.console.dto.SignupApproved;
import vn.tsolve.console.dto.SignupProgress;
import vn.tsolve.console.dto.SignupRejectRequest;
import vn.tsolve.console.dto.SignupRejected;
import vn.tsolve.console.dto.SignupReview;
import vn.tsolve.console.service.SignupReviewService;

@RestController
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Tag(name = "platform-console")
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
@Import(SignupReviewController.Actions.class)
public class SignupReviewController {
    private final SignupReviewService service;

    public SignupReviewController(SignupReviewService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/console/signups")
    @Operation(operationId = "listSignups", summary = "Sign-ups to review or the decided ones")
    @ApiResponse(responseCode = "400", description = "A bad view, page or page size")
    @PreAuthorize(ConsoleAccess.OPERATOR)
    public ResponseEntity<PagedModel<SignupReview>> listSignups(
            @RequestParam(defaultValue = "OPEN") String view,
            @RequestParam(defaultValue = "0") String page,
            @RequestParam(defaultValue = "20") String size) {
        return ResponseEntity.ok(new PagedModel<>(service.list(view, number(page, "page"), number(size, "size"))));
    }

    @GetMapping("/api/v1/console/signups/{signupId}/progress")
    @Operation(operationId = "getSignupProgress", summary = "The creation attempts of a Sign-up with their steps")
    @ApiResponse(responseCode = "404", description = "Unknown Sign-up")
    @PreAuthorize(ConsoleAccess.OPERATOR)
    public SignupProgress getSignupProgress(@PathVariable UUID signupId) {
        return service.progress(signupId);
    }

    // Spring's type mismatch response would omit the field name.
    private static int number(String value, String field) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException invalid) {
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), field);
        }
    }

    @RestController
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @Tag(name = "platform-console")
    @ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
    @Profile("!dev & !ops & !worker")
    public static class Actions {
        private final SignupReviewService service;

        public Actions(SignupReviewService service) {
            this.service = service;
        }

        @PostMapping("/api/v1/console/signups/{signupId}/approve")
        @Operation(operationId = "approveSignup", summary = "Create the Workspace of a Sign-up")
        @ApiResponse(responseCode = "404", description = "Unknown Sign-up")
        @ApiResponse(responseCode = "409", description = "The Sign-up has changed")
        @ApiResponse(responseCode = "502", description = "Workspace creation failed")
        @PreAuthorize(ConsoleAccess.OPERATOR)
        public SignupApproved approveSignup(
                @PathVariable UUID signupId, @Valid @RequestBody SignupApproveRequest request, Principal operator) {
            return service.approve(signupId, request.version(), operator.getName());
        }

        @PostMapping("/api/v1/console/signups/{signupId}/reject")
        @Operation(operationId = "rejectSignup", summary = "Reject a Sign-up with a reason")
        @ApiResponse(responseCode = "400", description = "A missing or long reason")
        @ApiResponse(responseCode = "404", description = "Unknown Sign-up")
        @ApiResponse(responseCode = "409", description = "The Sign-up has changed")
        @PreAuthorize(ConsoleAccess.OPERATOR)
        public SignupRejected rejectSignup(
                @PathVariable UUID signupId, @Valid @RequestBody SignupRejectRequest request, Principal operator) {
            return service.reject(signupId, request.version(), request.reason(), operator.getName());
        }
    }
}
