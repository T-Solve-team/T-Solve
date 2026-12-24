package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class SessionConfigBeansTest {

    @Test
    void buildsAccountRoleRepositoryAndDisablesServletFilterRegistration() {
        SessionConfig config = new SessionConfig();
        WebSessionFilter filter = mock(WebSessionFilter.class);

        assertThat(config.accountRoleRepository(mock(JdbcTemplate.class))).isNotNull();
        var registration = config.webSessionFilterRegistration(filter);
        assertThat(registration.getFilter()).isSameAs(filter);
        assertThat(registration.isEnabled()).isFalse();
    }
}
