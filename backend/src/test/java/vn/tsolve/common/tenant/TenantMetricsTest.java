package vn.tsolve.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.Tag;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TenantMetricsTest {

    private static final Pattern UUID_PATTERN =
            Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    @AfterEach
    void resetMetrics() {
        TenantMetrics.reset();
    }

    @Test
    @DisplayName("AC-016.1 AC-016.2 tags bound Workspace with its site name, not its UUID")
    void tagsBoundWorkspaceWithItsSiteName_AC_016_1_AC_016_2() {
        UUID idA = UUID.fromString("00000000-0000-4000-8000-00000000000a");
        FakeTenantContext context = new FakeTenantContext();
        TenantMetrics.install(context, id -> id.equals(idA) ? Optional.of("bluefin") : Optional.empty());

        Tag tag = context.runIn(idA, TenantMetrics::workspaceTag);

        assertThat(tag).isEqualTo(Tag.of("workspace", "bluefin"));
        assertThat(tag.getValue()).isNotEqualTo(idA.toString());
        assertThat(UUID_PATTERN.matcher(tag.getValue()).matches()).isFalse();
    }

    @Test
    @DisplayName("AC-016.1 tags _none when no Workspace is bound or the id is unknown")
    void tagsNoneWhenNothingOrAnUnknownWorkspaceIsBound_AC_016_1() {
        UUID idX = UUID.fromString("00000000-0000-4000-8000-000000000099");
        FakeTenantContext context = new FakeTenantContext();
        TenantMetrics.install(context, id -> Optional.empty());

        assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "_none"));

        Tag unknownTag = context.runIn(idX, TenantMetrics::workspaceTag);
        assertThat(unknownTag).isEqualTo(Tag.of("workspace", "_none"));
    }

    @Test
    @DisplayName("edge 104 tags _none without a catalog and throws nothing")
    void tagsNoneWithoutACatalog_edge_104() {
        UUID idA = UUID.fromString("00000000-0000-4000-8000-00000000000a");
        FakeTenantContext context = new FakeTenantContext();

        Tag tag = context.runIn(idA, TenantMetrics::workspaceTag);

        assertThat(tag).isEqualTo(Tag.of("workspace", "_none"));
    }

    @Test
    @DisplayName("edge 120 asks the catalog once per Workspace id and returns the cached site name")
    void asksTheCatalogOncePerWorkspace_edge_120() {
        UUID idA = UUID.fromString("00000000-0000-4000-8000-00000000000a");
        UUID idB = UUID.fromString("00000000-0000-4000-8000-00000000000b");
        FakeTenantContext context = new FakeTenantContext();
        Map<UUID, AtomicInteger> calls = new ConcurrentHashMap<>();
        TenantMetrics.install(context, id -> {
            calls.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
            if (id.equals(idA)) {
                return Optional.of("bluefin");
            }
            if (id.equals(idB)) {
                return Optional.of("coral");
            }
            return Optional.empty();
        });

        context.runIn(idA, () -> {
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
        });
        context.runIn(idB, () -> assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "coral")));

        assertThat(calls.get(idA).get()).isEqualTo(1);
        assertThat(calls.get(idB).get()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-016.1 edge 148 a failing catalog lookup tags _none, throws nothing and is not cached")
    void tagsNoneWhenTheCatalogLookupThrowsAndAsksAgain_AC_016_1_edge_148() {
        UUID idA = UUID.fromString("00000000-0000-4000-8000-00000000000a");
        FakeTenantContext context = new FakeTenantContext();
        AtomicInteger calls = new AtomicInteger();
        TenantMetrics.install(context, id -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("the Registry is restarting");
            }
            return Optional.of("bluefin");
        });

        context.runIn(idA, () -> {
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "_none"));
            assertThat(TenantMetrics.workspaceTag()).isEqualTo(Tag.of("workspace", "bluefin"));
        });

        assertThat(calls.get()).isEqualTo(2);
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
