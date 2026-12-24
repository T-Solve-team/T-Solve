package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ConsolePathsTest {

    private final ConsolePaths paths = ConsolePaths.of(
            "GET /api/v1/console/overview",
            "POST /api/v1/console/workspaces/{workspaceId}/suspend",
            "GET /api/v1/console/{unclosed/item",
            "GET /api/v1/console/{}/item");

    @ParameterizedTest
    @CsvSource({
        "GET, /api/v1/console/overview, true",
        "POST, /api/v1/console/workspaces/abc/suspend, true",
        "POST, /api/v1/console/workspaces//suspend, false",
        "GET, /api/v1/console/{unclosed/item, true",
        "GET, /api/v1/console/other/item, false",
        "GET, /api/v1/console/{}/item, true",
        "GET, /api/v1/console/x/item, false"
    })
    void matchesLiteralAndNonEmptyPlaceholderSegmentsOnly(String method, String path, boolean allowed) {
        assertThat(paths.allows(method, path)).isEqualTo(allowed);
    }
}
