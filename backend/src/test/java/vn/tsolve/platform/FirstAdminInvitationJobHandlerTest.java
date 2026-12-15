package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.service.impl.FirstAdminInvitationJobHandler;

@ExtendWith(OutputCaptureExtension.class)
class FirstAdminInvitationJobHandlerTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID ACCOUNT_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");

    @Test
    @DisplayName("AC-013.17 the handler type is platform.first-admin-invitation")
    void handlerTypeIsPlatformFirstAdminInvitation_AC_013_17() {
        TenantContext tenantContext = new ThreadLocalTenantContext(WORKSPACE_ID::equals);
        FirstAdminInvitationJobHandler handler = new FirstAdminInvitationJobHandler(tenantContext);

        assertThat(handler.handlerType())
                .isEqualTo("platform.first-admin-invitation")
                .isEqualTo(FirstAdminInvitationJobHandler.TYPE);
    }

    @Test
    @DisplayName("AC-013.18 edge 62 execute logs the bound Workspace id and the Account id at INFO and no email")
    void executeLogsWorkspaceIdAndAccountIdAtInfoWithoutEmail_AC_013_18_edge_62(CapturedOutput output) {
        TenantContext tenantContext = new ThreadLocalTenantContext(WORKSPACE_ID::equals);
        FirstAdminInvitationJobHandler handler = new FirstAdminInvitationJobHandler(tenantContext);

        tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID));

        assertThat(output.getOut().lines()).anySatisfy(line -> assertThat(line)
                .contains("INFO")
                .contains("FirstAdminInvitationJobHandler")
                .contains(WORKSPACE_ID.toString())
                .contains(ACCOUNT_ID.toString()));
        assertThat(output.getAll()).doesNotContain("@");

        assertThatCode(() -> tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID)))
                .doesNotThrowAnyException();
    }
}
