package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SessionConfigConsolePathsTest {

    @Test
    void letsAnOperatorSessionReadTheWorkspaceLoad_AC_011_1() {
        ConsolePaths paths = new SessionConfig().consolePaths();

        assertThat(paths.allows("GET", "/api/v1/console/workspaces")).isTrue();
        assertThat(paths.allows("POST", "/api/v1/console/workspaces")).isFalse();
    }

    @Test
    void letsAnOperatorSessionReadTheOverview_AC_011_1() {
        ConsolePaths paths = new SessionConfig().consolePaths();

        assertThat(paths.allows("GET", "/api/v1/console/overview")).isTrue();
        assertThat(paths.allows("POST", "/api/v1/console/overview")).isFalse();
    }
}
