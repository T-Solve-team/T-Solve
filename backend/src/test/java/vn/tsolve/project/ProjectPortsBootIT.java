package vn.tsolve.project;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.integration.ProjectJiraSyncRequestsAdapter;
import vn.tsolve.project.service.JiraSyncRequests;

/** The application, without the IT doubles, binds the real identity adapter for the post-activation sync. */
@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
@AutoConfigureMockMvc
@Import(TwoTenantDatabases.class)
class ProjectPortsBootIT {

    @Autowired
    private ApplicationContext context;

    @Test
    void bindsTheIdentityAdapterAsTheJiraSyncRequestsInUse_AC_014_4() {
        assertThat(context.getBeansOfType(JiraSyncRequests.class).values())
                .singleElement()
                .isInstanceOf(ProjectJiraSyncRequestsAdapter.class);
    }
}
