package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionOperations;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.entity.OperatorAuditEntry;
import vn.tsolve.console.repository.OperatorAuditEntryRepository;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

class CatalogOperatorAuditTrailTest {

    private static final Instant NOW = Instant.parse("2026-12-15T03:00:00Z");

    private final OperatorAuditEntryRepository repository = mock(OperatorAuditEntryRepository.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final CatalogOperatorAuditTrail trail = new CatalogOperatorAuditTrail(
            repository, catalog, TransactionOperations.withoutTransaction(), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void recordsTheScriptActionWithTheWorkspaceOfAKnownSite_AC_010_8() {
        UUID workspaceId = UUID.randomUUID();
        when(catalog.findBySiteName("bluefin")).thenReturn(Optional.of(workspace(workspaceId)));

        trail.record("ops-script:deploy", "suspend", "bluefin", "DONE");

        OperatorAuditEntry entry = stored();
        assertThat(entry.at()).isEqualTo(NOW);
        assertThat(entry.actor()).isEqualTo("ops-script:deploy");
        assertThat(entry.action()).isEqualTo("suspend");
        assertThat(entry.result()).isEqualTo("DONE");
        assertThat(entry.targetType()).isEqualTo(AuditTargetType.WORKSPACE);
        assertThat(entry.targetId()).isEqualTo(workspaceId);
        assertThat(entry.companyName()).isEqualTo("Bluefin Ltd");
        assertThat(entry.siteName()).isEqualTo("bluefin");
    }

    @Test
    void recordsTheSiteNameAloneWhenTheCatalogDoesNotKnowIt_AC_010_8() {
        when(catalog.findBySiteName("gone")).thenReturn(Optional.empty());

        trail.record("ops-script:deploy", "restore", "gone", "FAILED: snapshot");

        OperatorAuditEntry entry = stored();
        assertThat(entry.siteName()).isEqualTo("gone");
        assertThat(entry.targetType()).isNull();
        assertThat(entry.targetId()).isNull();
        assertThat(entry.companyName()).isNull();
        assertThat(entry.result()).isEqualTo("FAILED: snapshot");
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "NULL, suspend, bluefin, DONE",
                "' ', suspend, bluefin, DONE",
                "ops-script:deploy, '', bluefin, DONE",
                "ops-script:deploy, suspend, NULL, DONE",
                "ops-script:deploy, suspend, bluefin, ' '"
            },
            nullValues = "NULL")
    void throwsAndStoresNothingOnABlankArgument_AC_010_9(String actor, String action, String site, String result) {
        assertThatThrownBy(() -> trail.record(actor, action, site, result))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository, catalog);
    }

    @Test
    void throwsWhenTheEntryCannotBeWritten_AC_010_9() {
        when(catalog.findBySiteName("bluefin")).thenReturn(Optional.empty());
        doThrow(new DataIntegrityViolationException("too long"))
                .when(repository)
                .append(any());

        assertThatThrownBy(() -> trail.record("ops-script:deploy", "suspend", "bluefin", "DONE"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private OperatorAuditEntry stored() {
        var captor = ArgumentCaptor.forClass(OperatorAuditEntry.class);
        verify(repository).append(captor.capture());
        return captor.getValue();
    }

    private static WorkspaceSummary workspace(UUID id) {
        return new WorkspaceSummary(
                id,
                "bluefin",
                "Bluefin Ltd",
                WorkspaceStatus.ACTIVE,
                "bluefin.example",
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }
}
