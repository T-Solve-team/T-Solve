package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DuplicateKeyException;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.client.TenantInfoClient;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.impl.WorkspaceCatalogImpl;

@ExtendWith(OutputCaptureExtension.class)
class WorkspaceCatalogImplTest {

    private static final URI SITE = URI.create("https://acme.atlassian.net");
    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private final UUID workspaceId = UUID.randomUUID();
    private final RegistryRepository registry = mock(RegistryRepository.class);
    private final TenantContext tenant = mock(TenantContext.class);
    private final TenantInfoClient tenantInfo = mock(TenantInfoClient.class);
    private final WorkspaceCatalog catalog = new WorkspaceCatalogImpl(registry, tenant, tenantInfo);

    @BeforeEach
    void bindWorkspace() {
        when(tenant.requireWorkspaceId()).thenReturn(workspaceId);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("catalogLookups")
    void delegatesCatalogLookupsToRegistry(
            String label,
            BiFunction<RegistryRepository, UUID, Object> stubAndExpected,
            BiFunction<WorkspaceCatalog, UUID, Object> call,
            BiConsumer<RegistryRepository, UUID> verifyCall) {
        Object expected = stubAndExpected.apply(registry, workspaceId);

        assertThat(call.apply(catalog, workspaceId)).isEqualTo(expected);
        verifyCall.accept(registry, workspaceId);
        verifyNoMoreInteractions(registry);
        verifyNoInteractions(tenantInfo);
    }

    static Stream<Arguments> catalogLookups() {
        return Stream.of(
                arguments(
                        "findById",
                        (BiFunction<RegistryRepository, UUID, Object>) (reg, id) -> {
                            Optional<WorkspaceSummary> found = Optional.of(summary(id, null, null));
                            when(reg.findById(id)).thenReturn(found);
                            return found;
                        },
                        (BiFunction<WorkspaceCatalog, UUID, Object>) WorkspaceCatalog::findById,
                        (BiConsumer<RegistryRepository, UUID>)
                                (reg, id) -> verify(reg).findById(id)),
                arguments(
                        "findBySiteName",
                        (BiFunction<RegistryRepository, UUID, Object>) (reg, id) -> {
                            Optional<WorkspaceSummary> found = Optional.of(summary(id, null, null));
                            when(reg.findBySiteName("acme")).thenReturn(found);
                            return found;
                        },
                        (BiFunction<WorkspaceCatalog, UUID, Object>) (cat, id) -> cat.findBySiteName("acme"),
                        (BiConsumer<RegistryRepository, UUID>)
                                (reg, id) -> verify(reg).findBySiteName("acme")),
                arguments(
                        "findByCloudId",
                        (BiFunction<RegistryRepository, UUID, Object>) (reg, id) -> {
                            Optional<WorkspaceSummary> found = Optional.of(summary(id, SITE.toString(), CLOUD_ID));
                            when(reg.findByCloudId(CLOUD_ID)).thenReturn(found);
                            return found;
                        },
                        (BiFunction<WorkspaceCatalog, UUID, Object>) (cat, id) -> cat.findByCloudId(CLOUD_ID),
                        (BiConsumer<RegistryRepository, UUID>)
                                (reg, id) -> verify(reg).findByCloudId(CLOUD_ID)),
                arguments(
                        "findActive",
                        (BiFunction<RegistryRepository, UUID, Object>) (reg, id) -> {
                            List<WorkspaceSummary> found = List.of(summary(id, null, null));
                            when(reg.findByStatus(WorkspaceStatus.ACTIVE)).thenReturn(found);
                            return found;
                        },
                        (BiFunction<WorkspaceCatalog, UUID, Object>) (cat, id) -> cat.findActive(),
                        (BiConsumer<RegistryRepository, UUID>)
                                (reg, id) -> verify(reg).findByStatus(WorkspaceStatus.ACTIVE)),
                arguments(
                        "findAll",
                        (BiFunction<RegistryRepository, UUID, Object>) (reg, id) -> {
                            List<WorkspaceSummary> found = List.of(summary(id, null, null));
                            when(reg.findAll()).thenReturn(found);
                            return found;
                        },
                        (BiFunction<WorkspaceCatalog, UUID, Object>) (cat, id) -> cat.findAll(),
                        (BiConsumer<RegistryRepository, UUID>)
                                (reg, id) -> verify(reg).findAll()),
                arguments(
                        "countByStatus",
                        (BiFunction<RegistryRepository, UUID, Object>) (reg, id) -> {
                            Map<WorkspaceStatus, Long> counts =
                                    Map.of(WorkspaceStatus.ACTIVE, 2L, WorkspaceStatus.SUSPENDED, 1L);
                            when(reg.countByStatus()).thenReturn(counts);
                            return counts;
                        },
                        (BiFunction<WorkspaceCatalog, UUID, Object>) (cat, id) -> cat.countByStatus(),
                        (BiConsumer<RegistryRepository, UUID>)
                                (reg, id) -> verify(reg).countByStatus()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("successfulLinkCases")
    void normalisesAndLinksJiraSiteOrReturnsConcurrentWinner_AC_004_19_AC_004_23_AC_005_11(
            String label, String inputSite, boolean directWrite) {
        var updated = summary(workspaceId, SITE.toString(), CLOUD_ID);
        when(registry.findById(workspaceId))
                .thenReturn(Optional.of(summary(workspaceId, null, null)), Optional.of(updated));
        when(tenantInfo.readCloudId(SITE)).thenReturn(CLOUD_ID);
        when(registry.linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID))
                .thenReturn(directWrite ? Optional.of(updated) : Optional.empty());

        assertThat(catalog.linkJiraSite(inputSite)).isEqualTo(updated);
        verify(registry).linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID);
    }

    static Stream<Arguments> successfulLinkCases() {
        return Stream.of(
                arguments("direct link with normalisation", " HTTPS://ACME.Atlassian.Net/ ", true),
                arguments("concurrent same-site winner", SITE.toString(), false));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "http://acme.atlassian.net",
                "https:///jira",
                "https://acme.atlassian.net/jira",
                "https://user@acme.atlassian.net",
                "https://acme.atlassian.net:443",
                "https://acme.atlassian.net:",
                "https://acme.atlassian.net?",
                "https://acme.atlassian.net#",
                "https://127.0.0.1",
                "https://[::1]",
                "https://acme .atlassian.net"
            })
    void refusesInvalidSiteUrl_AC_004_21(String site) {
        assertThatThrownBy(() -> catalog.linkJiraSite(site))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG156");
                    assertThat(error.getField()).isEqualTo("jiraSiteUrl");
                });
        verifyNoInteractions(tenantInfo, registry);
    }

    @Test
    void translatesNonPublicDnsAnswerToInvalidSite_AC_004_21() {
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(workspaceId, null, null)));
        when(tenantInfo.readCloudId(SITE)).thenThrow(new TenantInfoClient.InvalidHostException());

        assertThatThrownBy(() -> catalog.linkJiraSite(SITE.toString()))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG156");
                    assertThat(error.getField()).isEqualTo("jiraSiteUrl");
                });
        verify(registry).findById(workspaceId);
        verifyNoMoreInteractions(registry);
    }

    @Test
    void unreadableTenantInfoLogsAndStoresNothing_AC_004_22(CapturedOutput output) {
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(workspaceId, null, null)));
        when(tenantInfo.readCloudId(SITE)).thenThrow(new TenantInfoClient.UnreadableException());

        assertThatThrownBy(() -> catalog.linkJiraSite(SITE.toString()))
                .isInstanceOf(WorkspaceCatalog.JiraSiteLinkRefusedException.class)
                .hasNoCause();
        assertThat(output).contains("Jira tenant information unreadable").contains(SITE.getHost());
        verify(registry).findById(workspaceId);
        verifyNoMoreInteractions(registry);
    }

    @Test
    void relinkingTheSameSiteChangesNothing_AC_004_23() {
        var linked = summary(workspaceId, SITE.toString(), CLOUD_ID);
        when(registry.findById(workspaceId)).thenReturn(Optional.of(linked));

        assertThat(catalog.linkJiraSite(" HTTPS://ACME.Atlassian.Net/ ")).isEqualTo(linked);
        verifyNoInteractions(tenantInfo);
        verify(registry).findById(workspaceId);
        verifyNoMoreInteractions(registry);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedInitialWorkspaceStates")
    void refusesLinkingDifferentSiteOrMissingWorkspace_AC_004_23(
            String label, Optional<WorkspaceSummary> initialWorkspace) {
        when(registry.findById(workspaceId)).thenReturn(initialWorkspace);

        assertThatThrownBy(() -> catalog.linkJiraSite("https://other.atlassian.net"))
                .isInstanceOf(WorkspaceCatalog.JiraSiteLinkRefusedException.class);
        verifyNoInteractions(tenantInfo);
        verify(registry).findById(workspaceId);
        verifyNoMoreInteractions(registry);
    }

    static Stream<Arguments> refusedInitialWorkspaceStates() {
        UUID id = UUID.randomUUID();
        return Stream.of(
                arguments("linked with cloudId and site", Optional.of(summary(id, SITE.toString(), CLOUD_ID))),
                arguments("linked with site only", Optional.of(summary(id, SITE.toString(), null))),
                arguments("missing Workspace", Optional.empty()));
    }

    @Test
    void refusesWhenAnotherRequestLinkedADifferentSiteFirst_AC_004_23() {
        when(registry.findById(workspaceId))
                .thenReturn(
                        Optional.of(summary(workspaceId, null, null)),
                        Optional.of(summary(workspaceId, "https://other.atlassian.net", CLOUD_ID)));
        when(tenantInfo.readCloudId(SITE)).thenReturn(CLOUD_ID);
        when(registry.linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> catalog.linkJiraSite(SITE.toString()))
                .isInstanceOf(WorkspaceCatalog.JiraSiteLinkRefusedException.class);
    }

    @Test
    void translatesDatabaseUniqueViolation_AC_004_24() {
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(workspaceId, null, null)));
        when(tenantInfo.readCloudId(SITE)).thenReturn(CLOUD_ID);
        when(registry.linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID))
                .thenThrow(new DuplicateKeyException("database detail"));

        assertThatThrownBy(() -> catalog.linkJiraSite(SITE.toString()))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG153"))
                .hasNoCause();
    }

    @Test
    void claimsNormalizedEmailForBoundWorkspace_AC_004_25() {
        when(registry.emailOwner("admin@acme.test")).thenReturn(Optional.of(workspaceId));

        catalog.claimEmail("  Admin@ACME.Test ");

        verify(registry).insertEmailIfAbsent("admin@acme.test", workspaceId);
        verify(registry).emailOwner("admin@acme.test");
        verifyNoMoreInteractions(registry);
    }

    @Test
    void refusesEmailClaimedByAnotherWorkspace_AC_004_26() {
        when(registry.emailOwner("admin@acme.test")).thenReturn(Optional.of(UUID.randomUUID()));

        assertThatThrownBy(() -> catalog.claimEmail("Admin@acme.test"))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG155");
                    assertThat(error.getField()).isEqualTo("email");
                });
        verify(registry).insertEmailIfAbsent("admin@acme.test", workspaceId);
        verify(registry).emailOwner("admin@acme.test");
    }

    private static WorkspaceSummary summary(UUID id, String site, String cloudId) {
        return new WorkspaceSummary(
                id,
                "acme",
                "Acme Co",
                WorkspaceStatus.ACTIVE,
                "acme.test",
                Optional.empty(),
                Optional.ofNullable(site),
                Optional.ofNullable(cloudId));
    }
}
