package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Task 7a (KAN-255): only the Platform Console, the {@code ops} runner and the seed may use {@code
 * WorkspaceProvisioning}. A source scan, no Docker.
 */
class ProvisioningSourceScanTest {

    private static final Path SOURCES = Path.of("src/main/java");
    private static final String INTERFACE_FILE = "vn/tsolve/platform/service/WorkspaceProvisioning.java";
    private static final String OPS_RUNNER = "vn/tsolve/platform/seed/OpsRunner.java";
    private static final String SEED_DIRECTORY = "vn/tsolve/platform/seed/";
    private static final String CONSOLE_DIRECTORY = "vn/tsolve/console/";
    /** Where the service lives, the seed (create only, below) and the Console (the only caller over HTTP). */
    private static final List<String> MAY_USE_IT =
            List.of("vn/tsolve/platform/service/", SEED_DIRECTORY, CONSOLE_DIRECTORY);

    private static final Pattern NAMES_IT = Pattern.compile("\\bWorkspaceProvisioning\\b");
    private static final Pattern NOT_CREATE =
            Pattern.compile("\\.\\s*(suspend|reactivate|resendFirstAdminInvitation)\\s*\\(");
    private static final Pattern CONTROLLER = Pattern.compile("@(Rest)?Controller\\b");
    private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*");

    @Test
    @DisplayName("AC-013.20 AC-004.28 edge 61 only the Console, the ops runner and the seed use WorkspaceProvisioning, "
            + "the seed only to create, and no controller outside the Console names it")
    void onlyTheConsoleOpsAndSeedUseWorkspaceProvisioning_AC_013_20_AC_004_28_edge_61() {
        Map<String, String> sources = productionSources();

        // Not vacuous: the scan means nothing until the interface it guards exists.
        assertThat(sources.containsKey(INTERFACE_FILE))
                .as("the interface file %s exists", INTERFACE_FILE)
                .isTrue();

        assertThat(filesOutsideTheAllowedPackages(sources))
                .as("files outside the Console, ops and seed that name WorkspaceProvisioning")
                .isEmpty();
        assertThat(seedFilesThatDoMoreThanCreate(sources))
                .as("seed files other than OpsRunner that call suspend, reactivate or resend")
                .isEmpty();
        assertThat(controllersOutsideTheConsole(sources))
                .as("controllers outside the Console that name WorkspaceProvisioning")
                .isEmpty();
    }

    @Test
    @DisplayName("edge 61 the scan flags a planted caller outside the allowed packages, a seed file that suspends and "
            + "a controller outside the Console, and passes the allowed ones")
    void theScanFlagsPlantedViolations_edge_61() {
        String usesIt = "import vn.tsolve.platform.service.WorkspaceProvisioning;\n"
                + "class X { WorkspaceProvisioning provisioning; void f() { provisioning.create(); } }\n";
        String suspends = "class Y { WorkspaceProvisioning p; void f() { p.suspend(\"a\"); } }\n";
        String controller = "@RestController class Z { WorkspaceProvisioning p; }\n";
        Map<String, String> planted = new TreeMap<>(Map.of(
                "vn/tsolve/ticket/service/impl/Sneaky.java",
                usesIt,
                "vn/tsolve/platform/seed/SeedRunner.java",
                usesIt,
                "vn/tsolve/platform/seed/SeedSuspender.java",
                suspends,
                OPS_RUNNER,
                suspends,
                "vn/tsolve/console/service/ConsoleService.java",
                usesIt,
                "vn/tsolve/platform/service/impl/WorkspaceProvisioningService.java",
                usesIt,
                "vn/tsolve/platform/web/SneakyController.java",
                controller,
                "vn/tsolve/identity/Mention.java",
                "/** The {@code WorkspaceProvisioning} is the caller. */ class M {}\n"));

        assertThat(filesOutsideTheAllowedPackages(planted))
                .containsExactly(
                        "vn/tsolve/platform/web/SneakyController.java", "vn/tsolve/ticket/service/impl/Sneaky.java");
        assertThat(seedFilesThatDoMoreThanCreate(planted))
                .containsExactly("vn/tsolve/platform/seed/SeedSuspender.java");
        assertThat(controllersOutsideTheConsole(planted))
                .containsExactly("vn/tsolve/platform/web/SneakyController.java");
    }

    private static List<String> filesOutsideTheAllowedPackages(Map<String, String> sources) {
        return namingIt(sources)
                .filter(path -> MAY_USE_IT.stream().noneMatch(path::startsWith))
                .toList();
    }

    private static List<String> seedFilesThatDoMoreThanCreate(Map<String, String> sources) {
        List<String> offenders = new ArrayList<>();
        sources.forEach((path, source) -> {
            if (path.startsWith(SEED_DIRECTORY)
                    && !path.equals(OPS_RUNNER)
                    && NOT_CREATE.matcher(withoutComments(source)).find()) {
                offenders.add(path);
            }
        });
        return offenders;
    }

    private static List<String> controllersOutsideTheConsole(Map<String, String> sources) {
        return namingIt(sources)
                .filter(path -> !path.startsWith(CONSOLE_DIRECTORY))
                .filter(path ->
                        CONTROLLER.matcher(withoutComments(sources.get(path))).find())
                .toList();
    }

    /** Paths of the sources that import or use the type in code; a mention in a comment does not count. */
    private static Stream<String> namingIt(Map<String, String> sources) {
        return sources.entrySet().stream()
                .filter(entry -> !entry.getKey().equals(INTERFACE_FILE))
                .filter(entry ->
                        NAMES_IT.matcher(withoutComments(entry.getValue())).find())
                .map(Map.Entry::getKey);
    }

    private static String withoutComments(String source) {
        return COMMENTS.matcher(source).replaceAll(" ");
    }

    /** Every production source, keyed by its path below {@code src/main/java}, sorted. */
    private static Map<String, String> productionSources() {
        Map<String, String> sources = new TreeMap<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            files.filter(file -> file.toString().endsWith(".java")).forEach(file -> {
                try {
                    sources.put(SOURCES.relativize(file).toString().replace('\\', '/'), Files.readString(file));
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            });
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return sources;
    }
}
