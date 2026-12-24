package vn.tsolve.common.security;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import jakarta.servlet.FilterChain;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class JiraAppWorkspaceGuardTest {

    private final JiraAppWorkspaceGuard.SuspensionLookup lookup = mock(JiraAppWorkspaceGuard.SuspensionLookup.class);
    private final SecurityProblemWriter problems = mock(SecurityProblemWriter.class);
    private final JiraAppWorkspaceGuard guard = new JiraAppWorkspaceGuard(lookup, problems);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    static Stream<Authentication> nonAuthenticatedJiraContexts() {
        JiraAppAuthentication unauthenticatedFit = new JiraAppAuthentication(
                new JiraAppPrincipal("cloud-1", "account-1", "https://api.atlassian.com/ex/jira/cloud-1"),
                List.of(new SimpleGrantedAuthority("ROLE_" + Roles.JIRA_APP)));
        unauthenticatedFit.setAuthenticated(false);
        return Stream.of(null, unauthenticatedFit);
    }

    @ParameterizedTest
    @MethodSource("nonAuthenticatedJiraContexts")
    void skipsLookupWhenNotAuthenticatedAsJiraApp(Authentication authentication) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/jira-app/probe");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        guard.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(lookup, problems);
    }
}
