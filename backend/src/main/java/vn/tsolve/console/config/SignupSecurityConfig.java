package vn.tsolve.console.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import vn.tsolve.common.security.SecurityProblemWriter;
import vn.tsolve.platform.web.HostClassifier;

/**
 * The chain of the public sign-up API (AC-011.2): base domain only, no session and no cookie read (the web chain's
 * session filter is not in it), no CSRF since no cookie authenticates, and no Workspace bound (the Tenant Resolver
 * binds none on the base domain). Runs before the web app's chain and matches only {@code /api/v1/signups/**}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET) // no HttpSecurity in `ops`
public class SignupSecurityConfig {

    public static final String PATHS = "/api/v1/signups/**";

    // Reject a wrong host before even the tenant resolver can echo a secret URL in its refusal (BUG-519).
    @Bean
    FilterRegistrationBean<BaseDomainOnlyFilter> signupHostGuard(
            ObjectMapper mapper, @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String template) {
        var registration = new FilterRegistrationBean<>(
                new BaseDomainOnlyFilter(hostsOrNull(template), new SecurityProblemWriter(mapper)));
        registration.addUrlPatterns("/api/v1/signups/*");
        registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER - 11);
        return registration;
    }

    @Bean
    @Order(2)
    SecurityFilterChain signupSecurityChain(
            HttpSecurity http, FilterRegistrationBean<BaseDomainOnlyFilter> signupHostGuard) throws Exception {
        return http.securityMatcher(PATHS)
                .addFilterBefore(signupHostGuard.getFilter(), SecurityContextHolderFilter.class)
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                .build();
    }

    static HostClassifier hostsOrNull(String siteOriginTemplate) {
        try {
            return HostClassifier.fromTemplate(siteOriginTemplate);
        } catch (IllegalStateException noBaseDomain) {
            return null;
        }
    }
}
