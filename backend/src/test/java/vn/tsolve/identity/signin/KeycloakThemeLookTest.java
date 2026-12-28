package vn.tsolve.identity.signin;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** BUG-786: the theme files hold the look of the signed-out pages. Reads the files only; no Keycloak needed. */
class KeycloakThemeLookTest {

    private static final Path LOGIN = Path.of("../infra/keycloak/themes/tsolve/login");

    @Test
    @DisplayName("BUG-786 the theme has the running header, the title plate, its own Archivo and no shadow card")
    void themeHasTheLookOfTheSignedOutPages_BUG_786() throws IOException {
        String template = Files.readString(LOGIN.resolve("template.ftl"));
        String css = Files.readString(LOGIN.resolve("resources/css/tsolve.css"));

        assertThat(template).contains("class=\"ts-header\"", "class=\"ts-plate\"", "class=\"ts-sheet\"");
        assertThat(css).contains("Archivo", "@media (max-width: 760px)").doesNotContain("box-shadow", "#1d4ed8");
        assertThat(ThemePageScan.cssUrls(css)).isNotEmpty().allSatisfy(url -> {
            assertThat(url).startsWith("../");
            assertThat(LOGIN.resolve("resources/css").resolve(url)).isRegularFile();
        });
        assertThat(LOGIN.resolve("resources/fonts/OFL.txt")).isRegularFile();
    }
}
