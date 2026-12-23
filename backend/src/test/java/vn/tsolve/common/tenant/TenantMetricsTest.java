package vn.tsolve.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.micrometer.core.instrument.Tag;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class TenantMetricsTest {

    private static final UUID ID_A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID ID_B = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final UUID ID_X = UUID.fromString("00000000-0000-4000-8000-000000000099");
    private static final Pattern UUID_PATTERN =
            Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    @AfterEach
    void resetMetrics() {
        RequestContextHolder.resetRequestAttributes();
        TenantMetrics.reset();
    }

    @Test
    @DisplayName("AC-016.1 AC-016.2 tags bound Workspace with its site name, not its UUID")
    void tagsBoundWorkspaceWithItsSiteName_AC_016_1_AC_016_2() {
        FakeTenantContext context = new FakeTenantContext();
        TenantMetrics.install(context, id -> id.equals(ID_A) ? Optional.of("bluefin") : Optional.empty());

        Tag tag = context.runIn(ID_A, TenantMetrics::workspaceTag);

        assertThat(tag).isEqualTo(Tag.of("workspace", "bluefin"));
        assertThat(tag.getValue()).isNotEqualTo(ID_A.toString());
        assertThat(UUID_PATTERN.matcher(tag.getValue()).matches()).isFalse();
    }

    static Stream<Supplier<Tag>> noneTagCases() {
        return Stream.of(
                () -> {
                    FakeTenantContext context = new FakeTenantContext();
                    return context.runIn(ID_A, TenantMetrics::workspaceTag);
                },
                () -> {
                    FakeTenantContext context = new FakeTenantContext();
                    TenantMetrics.install(context, id -> Optional.of("bluefin"));
                    TenantMetrics.install(null, id -> Optional.of("bluefin"));
                    return context.runIn(ID_A, TenantMetrics::workspaceTag);
                },
                () -> {
                    FakeTenantContext context = new FakeTenantContext();
                    TenantMetrics.install(context, id -> Optional.of("bluefin"));
                    TenantMetrics.install(context, null);
                    return context.runIn(ID_A, TenantMetrics::workspaceTag);
                },
                () -> {
                    FakeTenantContext context = new FakeTenantContext();
                    TenantMetrics.install(context, id -> Optional.empty());
                    return TenantMetrics.workspaceTag();
                },
                () -> {
                    FakeTenantContext context = new FakeTenantContext();
                    TenantMetrics.install(context, id -> Optional.empty());
                    return context.runIn(ID_X, TenantMetrics::workspaceTag);
                },
                () -> {
                    FakeTenantContext context = new FakeTenantContext();
                    TenantMetrics.install(context, id -> Optional.of("   "));
                    return context.runIn(ID_A, TenantMetrics::workspaceTag);
                });
    }

    @ParameterizedTest
    @MethodSource("noneTagCases")
    @DisplayName("AC-016.1 edge 104 tags _none when uninstalled, unbound, unknown or blank")
    void tagsNoneWhenUninstalledUnboundUnknownOrBlank_AC_016_1_edge_104(Supplier<Tag> lookup) {
        assertThat(lookup.get()).isEqualTo(Tag.of("workspace", "_none"));
    }

    @Test
    @DisplayName("edge 120 asks the catalog once per Workspace id and returns the cached site name")
    void asksTheCatalogOncePerWorkspace_edge_120() {
        FakeTenantContext context = new FakeTenantContext();
        Map<UUID, AtomicInteger> calls = new ConcurrentHashMap<>();
        TenantMetrics.install(context, id -> {
            calls.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
            if (id.equals(ID_A)) {
                return Optional.of("bluefin");
            }
            if (id.equals(ID_B)) {
                return Optional.of("coral");
            }
            return Optional.empty();
        });

        context.runIn(ID_A, () -> {
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
        });
        context.runIn(ID_B, () -> assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "coral")));

        assertThat(calls.get(ID_A).get()).isEqualTo(1);
        assertThat(calls.get(ID_B).get()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-016.1 edge 148 a failing catalog lookup tags _none, throws nothing and is not cached")
    void tagsNoneWhenTheCatalogLookupThrowsAndAsksAgain_AC_016_1_edge_148() {
        FakeTenantContext context = new FakeTenantContext();
        AtomicInteger calls = new AtomicInteger();
        TenantMetrics.install(context, id -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("the Registry is restarting");
            }
            return Optional.of("bluefin");
        });

        context.runIn(ID_A, () -> {
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "_none"));
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
        });

        assertThat(calls.get()).isEqualTo(2);
    }

    static Stream<Arguments> uninstallCases() {
        FakeTenantContext owner = new FakeTenantContext();
        FakeTenantContext other = new FakeTenantContext();
        return Stream.of(
                Arguments.of((Runnable) () -> TenantMetrics.uninstall(owner), owner, "_none"),
                Arguments.of(
                        (Runnable) () -> {
                            TenantMetrics.install(owner, id -> Optional.of("bluefin"));
                            TenantMetrics.uninstall(other);
                        },
                        owner,
                        "bluefin"),
                Arguments.of(
                        (Runnable) () -> {
                            TenantMetrics.install(owner, id -> Optional.of("bluefin"));
                            TenantMetrics.uninstall(owner);
                        },
                        owner,
                        "_none"));
    }

    @ParameterizedTest
    @MethodSource("uninstallCases")
    void uninstallsOnlyForTheInstallingOwner(Runnable action, FakeTenantContext context, String expectedWorkspace) {
        action.run();

        assertThat(context.runIn(ID_A, TenantMetrics::workspaceTag)).isEqualTo(Tag.of("workspace", expectedWorkspace));
    }

    @Test
    void labelCurrentRequestIgnoresFinishedRequest() {
        FakeTenantContext context = new FakeTenantContext();
        TenantMetrics.install(context, id -> Optional.of("bluefin"));
        ServletRequestAttributes attributes = new ServletRequestAttributes(new MockHttpServletRequest());
        attributes.requestCompleted();
        RequestContextHolder.setRequestAttributes(attributes);

        assertThatCode(() -> context.runIn(ID_A, TenantMetrics::labelCurrentRequest))
                .doesNotThrowAnyException();
    }

    private static final class FakeTenantContext implements TenantContext {

        private final ThreadLocal<UUID> current = new ThreadLocal<>();

        @Override
        public Optional<UUID> currentWorkspaceId() {
            return Optional.ofNullable(current.get());
        }

        @Override
        public UUID requireWorkspaceId() {
            UUID id = current.get();
            if (id == null) {
                throw new NoTenantException("no workspace bound");
            }
            return id;
        }

        @Override
        public <T> T runIn(UUID workspaceId, Supplier<T> action) {
            UUID previous = current.get();
            current.set(workspaceId);
            try {
                return action.get();
            } finally {
                if (previous == null) {
                    current.remove();
                } else {
                    current.set(previous);
                }
            }
        }

        @Override
        public void runIn(UUID workspaceId, Runnable action) {
            runIn(workspaceId, () -> {
                action.run();
                return null;
            });
        }
    }
}
