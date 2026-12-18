package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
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

    @Test
    void normalisesSiteAndStoresBothValuesOnBoundWorkspace_AC_004_19() {
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(null, null)));
        when(tenantInfo.readCloudId(SITE)).thenReturn(CLOUD_ID);
        var updated = summary(SITE.toString(), CLOUD_ID);
        when(registry.linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID)).thenReturn(Optional.of(updated));

        assertThat(catalog.linkJiraSite(" HTTPS://ACME.Atlassian.Net/ ")).isEqualTo(updated);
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
                "https://[::1]"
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
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(null, null)));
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
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(null, null)));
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
        var linked = summary(SITE.toString(), CLOUD_ID);
        when(registry.findById(workspaceId)).thenReturn(Optional.of(linked));

        assertThat(catalog.linkJiraSite(" HTTPS://ACME.Atlassian.Net/ ")).isEqualTo(linked);
        verifyNoInteractions(tenantInfo);
        verify(registry).findById(workspaceId);
        verifyNoMoreInteractions(registry);
    }

    @Test
    void refusesADifferentSiteOnALinkedWorkspace_AC_004_23() {
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(SITE.toString(), CLOUD_ID)));

        assertThatThrownBy(() -> catalog.linkJiraSite("https://other.atlassian.net"))
                .isInstanceOf(WorkspaceCatalog.JiraSiteLinkRefusedException.class);
        verifyNoInteractions(tenantInfo);
        verify(registry).findById(workspaceId);
        verifyNoMoreInteractions(registry);
    }

    @Test
    void returnsTheWinningLinkWhenTheSameSiteWasLinkedConcurrently_AC_004_23_AC_005_11() {
        var linked = summary(SITE.toString(), CLOUD_ID);
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(null, null)), Optional.of(linked));
        when(tenantInfo.readCloudId(SITE)).thenReturn(CLOUD_ID);
        when(registry.linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID)).thenReturn(Optional.empty());

        assertThat(catalog.linkJiraSite(SITE.toString())).isEqualTo(linked);
        verify(registry).linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID);
    }

    @Test
    void refusesWhenAnotherRequestLinkedADifferentSiteFirst_AC_004_23() {
        when(registry.findById(workspaceId))
                .thenReturn(
                        Optional.of(summary(null, null)),
                        Optional.of(summary("https://other.atlassian.net", CLOUD_ID)));
        when(tenantInfo.readCloudId(SITE)).thenReturn(CLOUD_ID);
        when(registry.linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> catalog.linkJiraSite(SITE.toString()))
                .isInstanceOf(WorkspaceCatalog.JiraSiteLinkRefusedException.class);
    }

    @Test
    void translatesDatabaseUniqueViolation_AC_004_24() {
        when(registry.findById(workspaceId)).thenReturn(Optional.of(summary(null, null)));
        when(tenantInfo.readCloudId(SITE)).thenReturn(CLOUD_ID);
        when(registry.linkJiraSite(workspaceId, SITE.toString(), CLOUD_ID))
                .thenThrow(new DuplicateKeyException("database detail"));

        assertThatThrownBy(() -> catalog.linkJiraSite(SITE.toString()))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG153"))
                .hasNoCause();
    }

    private WorkspaceSummary summary(String site, String cloudId) {
        return new WorkspaceSummary(
                workspaceId,
                "acme",
                "Acme Co",
                WorkspaceStatus.ACTIVE,
                "acme.test",
                Optional.empty(),
                Optional.ofNullable(site),
                Optional.ofNullable(cloudId));
    }
}
