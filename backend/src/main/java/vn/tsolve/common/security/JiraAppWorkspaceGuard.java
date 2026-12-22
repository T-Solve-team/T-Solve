package vn.tsolve.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Only suspension is shared across Jira App handlers. Each handler still resolves and binds its own Workspace. */
public final class JiraAppWorkspaceGuard extends OncePerRequestFilter {

    @FunctionalInterface
    public interface SuspensionLookup {
        boolean isSuspended(String cloudId);
    }

    private static final Logger LOG = LoggerFactory.getLogger(JiraAppWorkspaceGuard.class);

    private final SuspensionLookup lookup;
    private final SecurityProblemWriter problems;

    JiraAppWorkspaceGuard(SuspensionLookup lookup, SecurityProblemWriter problems) {
        this.lookup = lookup;
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JiraAppAuthentication fit && fit.isAuthenticated()) {
            boolean suspended;
            try {
                suspended = lookup.isSuspended(fit.getPrincipal().cloudId());
            } catch (RuntimeException failure) {
                LOG.error("Jira Workspace lookup failed: {}", failure.getClass().getSimpleName());
                problems.write(request, response, HttpStatus.INTERNAL_SERVER_ERROR, SecurityProblemWriter.MSG06);
                return;
            }
            if (suspended) {
                problems.write(request, response, HttpStatus.FORBIDDEN, SecurityProblemWriter.MSG150);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
