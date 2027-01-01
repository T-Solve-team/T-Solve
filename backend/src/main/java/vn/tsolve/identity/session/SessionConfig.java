package vn.tsolve.identity.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.common.security.SecurityProblemWriter;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountRoleRepository;
import vn.tsolve.identity.signin.AuthHosts;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceLookup;

/** The {@link WebSessionFilter} bean that {@code SecurityConfig} adds to the web chain (Q5: always). */
@Configuration(proxyBeanMethods = false)
class SessionConfig {

    @Bean
    WebSessionFilter webSessionFilter(
            WebSessionStore store,
            SessionCookie cookies,
            AuthHosts hosts,
            WorkspaceLookup workspaces,
            TenantScope scope,
            AccountRepository accounts,
            AccountRoleRepository roles,
            IdentityClock clock,
            ApplicationEventPublisher events,
            ObjectMapper mapper,
            OperatorAllowList operatorList,
            ConsolePaths consolePaths) {
        return new WebSessionFilter(
                store,
                cookies,
                hosts,
                workspaces,
                scope,
                accounts,
                roles,
                clock,
                events,
                new SecurityProblemWriter(mapper),
                operatorList,
                consolePaths);
    }

    /** What an Operator session may call on admin.: logout and each Console endpoint as it lands (platform-console). */
    @Bean
    ConsolePaths consolePaths() {
        return ConsolePaths.of(
                "POST /api/v1/auth/logout",
                "GET /api/v1/console/audit",
                "GET /api/v1/console/overview",
                "GET /api/v1/console/signups",
                "GET /api/v1/console/signups/{signupId}/progress",
                "POST /api/v1/console/signups/{signupId}/approve",
                "POST /api/v1/console/signups/{signupId}/reject",
                "GET /api/v1/console/workspaces",
                "POST /api/v1/console/workspaces/{workspaceId}/suspend",
                "POST /api/v1/console/workspaces/{workspaceId}/reactivate",
                "POST /api/v1/console/workspaces/{workspaceId}/invitation");
    }

    @Bean
    AccountRoleRepository accountRoleRepository(JdbcTemplate jdbc) {
        return new AccountRoleRepository(jdbc);
    }

    /** Boot would also add a filter bean to the servlet container, where it would run outside the web chain. */
    @Bean
    FilterRegistrationBean<WebSessionFilter> webSessionFilterRegistration(WebSessionFilter filter) {
        FilterRegistrationBean<WebSessionFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
