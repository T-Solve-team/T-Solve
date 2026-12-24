package vn.tsolve.console.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.tsolve.common.security.SecurityProblemWriter;
import vn.tsolve.platform.web.HostClassifier;
import vn.tsolve.platform.web.HostKind;

/**
 * Serves the sign-up endpoints on the base domain only (AC-011.2, edge E17): a Workspace site, {@code admin.},
 * {@code login.}, {@code api.} or an unknown host gets 404. Fails closed when the base domain is not configured.
 */
class BaseDomainOnlyFilter extends OncePerRequestFilter {

    private final HostClassifier hosts;
    private final SecurityProblemWriter problems;

    /** @param hosts null when {@code TSOLVE_SITE_ORIGIN_TEMPLATE} names no base domain: every request is refused */
    BaseDomainOnlyFilter(HostClassifier hosts, SecurityProblemWriter problems) {
        this.hosts = hosts;
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (hosts == null || !(hosts.classify(request.getHeader("Host")) instanceof HostKind.BaseDomain)) {
            // SecurityProblemWriter uses the URI as the problem instance. It can contain a one-use secret.
            var safe = new HttpServletRequestWrapper(request) {
                @Override
                public String getRequestURI() {
                    return "/api/v1/signups";
                }
            };
            problems.write(safe, response, HttpStatus.NOT_FOUND, SecurityProblemWriter.MSG06);
            return;
        }
        chain.doFilter(request, response);
    }
}
