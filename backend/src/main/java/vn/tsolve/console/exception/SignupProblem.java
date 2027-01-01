package vn.tsolve.console.exception;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;
import vn.tsolve.common.exception.ProblemDetails;

/** Handled by GlobalExceptionHandler's MVC error response path, including Retry-After. */
public final class SignupProblem extends ErrorResponseException {
    private SignupProblem(HttpStatus status, Map<String, Object> params) {
        super(status, ProblemDetails.of(status, ProblemDetails.UNEXPECTED_ERROR, params), null);
    }

    public static SignupProblem freeMail() {
        var problem = new SignupProblem(HttpStatus.UNPROCESSABLE_ENTITY, Map.of("reason", "FREE_MAIL"));
        ProblemDetails.withFieldErrors(
                problem.getBody(),
                List.of(new ProblemDetails.FieldError(
                        "email", ProblemDetails.UNEXPECTED_ERROR, Map.of("reason", "FREE_MAIL"))));
        return problem;
    }

    public static SignupProblem wrong(int left) {
        return new SignupProblem(HttpStatus.UNPROCESSABLE_ENTITY, Map.of("reason", "WRONG_CODE", "triesLeft", left));
    }

    public static SignupProblem refused(String reason) {
        return new SignupProblem(HttpStatus.UNPROCESSABLE_ENTITY, Map.of("reason", reason));
    }

    public static SignupProblem verifyAgain() {
        return new SignupProblem(HttpStatus.UNAUTHORIZED, Map.of("reason", "VERIFY_AGAIN"));
    }

    /** A 400 or 409 that points at one field; the code is a message id, or MSG06 with a reason. */
    public static SignupProblem field(HttpStatus status, String field, String code, Map<String, Object> params) {
        var problem = new SignupProblem(status, Map.of());
        ProblemDetails.withFieldErrors(problem.getBody(), List.of(new ProblemDetails.FieldError(field, code, params)));
        return problem;
    }

    public static SignupProblem conflict(String status, String operator, String at) {
        return new SignupProblem(HttpStatus.CONFLICT, Map.of("status", status, "operator", operator, "at", at));
    }

    public static SignupProblem creationFailed(String step, boolean cleanupNeeded) {
        return badGateway(new HashMap<>(Map.of("step", step)), cleanupNeeded);
    }

    /** A creation refused for one field: its message id, or else the refusal's sentence (AC-004.6). */
    public static SignupProblem fieldRefused(
            String step, String taken, String field, String code, String rule, boolean cleanupNeeded) {
        var params = new HashMap<String, Object>(Map.of("step", step, "field", field));
        if (taken != null) params.put("taken", taken);
        if (code != null) params.put("code", code);
        else params.put("rule", rule);
        return badGateway(params, cleanupNeeded);
    }

    private static SignupProblem badGateway(Map<String, Object> params, boolean cleanupNeeded) {
        if (cleanupNeeded) params.put("cleanupNeeded", "true");
        return new SignupProblem(HttpStatus.BAD_GATEWAY, params);
    }

    public static SignupProblem provisioning() {
        return new SignupProblem(HttpStatus.CONFLICT, Map.of("reason", "PROVISIONING"));
    }

    public static SignupProblem limited(long seconds) {
        var problem = new SignupProblem(HttpStatus.TOO_MANY_REQUESTS, Map.of("retryAfterSeconds", seconds));
        problem.getHeaders().set(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        return problem;
    }
}
