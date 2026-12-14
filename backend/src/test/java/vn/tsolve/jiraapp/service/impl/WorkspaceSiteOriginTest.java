package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.ObjectProvider;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** The Workspace site origin behind the panel's links (jira-app AC-015.1, AC-015.2). */
class WorkspaceSiteOriginTest {

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                // catalog present, template, site name, expected origin
                "false, https://{slug}.tsolve.io.vn, acme, NULL",
                "true, NULL, acme, NULL",
                "true, https://tsolve.io.vn, acme, NULL",
                "true, https://{slug}.tsolve.io.vn, '  ', NULL",
                "true, https://{slug}.tsolve.io.vn/, ' acme ', https://acme.tsolve.io.vn"
            })
    @SuppressWarnings("unchecked")
    void buildsTheOriginOnlyFromACatalogEntryAndAUsableTemplate_AC_015_1(
            boolean hasCatalog, String template, String siteName, String expected) {
        ObjectProvider<WorkspaceCatalog> catalogs = mock(ObjectProvider.class);
        WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
        when(catalogs.getIfAvailable()).thenReturn(hasCatalog ? catalog : null);
        when(catalog.findByCloudId("cloud-1"))
                .thenReturn(Optional.of(new WorkspaceSummary(
                        UUID.randomUUID(),
                        siteName,
                        "Acme",
                        null,
                        null,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of("cloud-1"))));

        assertThat(new WorkspaceSiteOrigin(catalogs, template).of("cloud-1")).isEqualTo(Optional.ofNullable(expected));
    }
}
