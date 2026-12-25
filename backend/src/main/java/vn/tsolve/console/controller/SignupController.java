package vn.tsolve.console.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.dto.SignupAttemptState;
import vn.tsolve.console.dto.SignupCodeCheck;
import vn.tsolve.console.dto.SignupCodeRequest;
import vn.tsolve.console.dto.SignupCodeSent;
import vn.tsolve.console.dto.SignupEmailCheck;
import vn.tsolve.console.dto.SignupReceived;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.dto.SignupVerified;
import vn.tsolve.console.dto.SiteNameAnswer;
import vn.tsolve.console.service.SignupCodeService;
import vn.tsolve.console.service.SignupService;

@RestController
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequestMapping("/api/v1/signups")
@Tag(name = "signup")
@PreAuthorize("permitAll()")
public class SignupController {
    private final SignupCodeService service;
    private final SignupService signups;

    public SignupController(SignupCodeService service, SignupService signups) {
        this.service = service;
        this.signups = signups;
    }

    @GetMapping("/site-names/{siteName}")
    @Operation(operationId = "checkSignupSiteName", summary = "Check a site name live")
    @ApiResponse(responseCode = "401", description = "No valid verification token")
    @ApiResponse(responseCode = "429", description = "Too many checks for this token")
    public SiteNameAnswer checkSignupSiteName(
            @PathVariable @Size(max = 100) String siteName,
            // Optional here so that a missing header is a 401 from the service, not a 400.
            @Parameter(required = true) @RequestHeader(name = "X-Signup-Token", required = false) String token) {
        return signups.checkSiteName(token, siteName);
    }

    @PostMapping
    @Operation(operationId = "submitSignup", summary = "Store the Sign-up in PENDING_APPROVAL")
    @ApiResponse(responseCode = "400", description = "Company name or site name refused")
    @ApiResponse(responseCode = "401", description = "No valid verification token")
    @ApiResponse(responseCode = "409", description = "Site name or domain held, or a Sign-up is provisioning")
    public ResponseEntity<SignupReceived> submitSignup(
            @RequestBody SignupSubmit input,
            @Parameter(required = true) @RequestHeader(name = "X-Signup-Token", required = false) String token) {
        return ResponseEntity.status(HttpStatus.CREATED).body(signups.submit(token, input));
    }

    @GetMapping("/email-checks")
    @Operation(operationId = "checkSignupEmail", summary = "Check free-mail and Google Workspace MX records")
    @ApiResponse(responseCode = "429", description = "Too many email checks")
    public SignupEmailCheck checkSignupEmail(
            @RequestParam @NotBlank @Email @Size(max = 320) String email, HttpServletRequest request) {
        return service.check(email, request.getRemoteAddr());
    }

    @PostMapping("/codes")
    @Operation(operationId = "requestSignupCode", summary = "Send a code and a Verify link")
    @ApiResponse(responseCode = "400", description = "Invalid email")
    @ApiResponse(responseCode = "422", description = "Free-mail domain")
    @ApiResponse(responseCode = "429", description = "Too many codes")
    public ResponseEntity<SignupCodeSent> requestSignupCode(
            @Valid @RequestBody SignupCodeRequest input, HttpServletRequest request) {
        return ResponseEntity.accepted().body(service.request(input.email(), request.getRemoteAddr()));
    }

    @PostMapping("/codes/verify")
    @Operation(operationId = "verifySignupCode", summary = "Check the code of an attempt")
    @ApiResponse(responseCode = "422", description = "Wrong or unavailable code")
    public SignupVerified verifySignupCode(@Valid @RequestBody SignupCodeCheck check) {
        return service.verify(check);
    }

    @GetMapping("/links/{token}")
    @Operation(operationId = "openSignupLink", summary = "Open the one-use Verify link")
    public ResponseEntity<Void> openSignupLink(@PathVariable String token) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(service.link(token))
                .header("Referrer-Policy", "no-referrer")
                .build();
    }

    @GetMapping("/attempts/{attemptId}")
    @Operation(operationId = "getSignupAttempt", summary = "Check whether an attempt has been verified")
    public SignupAttemptState getSignupAttempt(@PathVariable String attemptId) {
        return service.poll(attemptId);
    }
}
