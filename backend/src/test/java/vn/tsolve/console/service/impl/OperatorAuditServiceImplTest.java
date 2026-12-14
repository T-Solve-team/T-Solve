package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.console.dto.OperatorAuditRecord;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.entity.OperatorAuditEntry;
import vn.tsolve.console.mapper.OperatorAuditMapper;
import vn.tsolve.console.repository.OperatorAuditEntryRepository;
import vn.tsolve.console.repository.OperatorAuditQuery;

class OperatorAuditServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-15T03:00:00Z");

    private final OperatorAuditEntryRepository repository = mock(OperatorAuditEntryRepository.class);
    private final OperatorAuditServiceImpl service = new OperatorAuditServiceImpl(
            repository, Mappers.getMapper(OperatorAuditMapper.class), Clock.fixed(NOW, ZoneOffset.UTC));

    @ParameterizedTest
    @ValueSource(ints = {51, 0, -1})
    void answers400OnTheSizeAndListsNothing_AC_010_7(int size) {
        assertThatThrownBy(() -> service.list(null, null, null, null, null, null, 0, size))
                .isInstanceOfSatisfying(MessageCodeException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(400);
                    assertThat(e.getField()).isEqualTo("size");
                });
        verifyNoInteractions(repository);
    }

    @Test
    void answers400OnTheRangeEndingBeforeItStarts_AC_010_7() {
        Instant from = NOW;
        Instant to = NOW.minusSeconds(1);

        assertThatThrownBy(() -> service.list(null, null, null, null, from, to, 0, 50))
                .isInstanceOfSatisfying(MessageCodeException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(OperatorAuditServiceImpl.MSG_BAD_RANGE);
                    assertThat(e.getField()).isEqualTo("to");
                });
        verifyNoInteractions(repository);
    }

    @Test
    void filtersByWorkspaceActorActionAndRange_AC_010_4() {
        UUID workspaceId = UUID.randomUUID();
        var entry = new OperatorAuditEntry(
                UUID.randomUUID(),
                NOW,
                "ops-script:deploy",
                "suspend",
                AuditTargetType.WORKSPACE,
                workspaceId,
                "Bluefin",
                "bluefin",
                null,
                null,
                null,
                null,
                "DONE",
                null);
        when(repository.count(any())).thenReturn(51L);
        when(repository.find(any(), eq(50L), eq(50))).thenReturn(List.of(entry));

        var page = service.list(" suspend ", "ops-script:deploy", workspaceId, null, NOW.minusSeconds(60), NOW, 1, 50);

        var query = ArgumentCaptor.forClass(OperatorAuditQuery.class);
        verify(repository).find(query.capture(), eq(50L), eq(50));
        assertThat(query.getValue())
                .isEqualTo(new OperatorAuditQuery(
                        "suspend",
                        "ops-script:deploy",
                        AuditTargetType.WORKSPACE,
                        workspaceId,
                        NOW.minusSeconds(60),
                        NOW));
        assertThat(page.getTotalElements()).isEqualTo(51);
        assertThat(page.getContent())
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.actor()).isEqualTo("ops-script:deploy");
                    assertThat(row.action()).isEqualTo("suspend");
                    assertThat(row.targetType()).isEqualTo("WORKSPACE");
                });
    }

    @Test
    void recordsAConsoleActionWithTheTimeOfTheCall_AC_010_1() {
        UUID workspaceId = UUID.randomUUID();
        service.record(new OperatorAuditRecord(
                "operator@tsolve.io.vn",
                "WORKSPACE_SUSPENDED",
                AuditTargetType.WORKSPACE,
                workspaceId,
                "Bluefin",
                "bluefin",
                null,
                "NON_PAYMENT",
                "Paused",
                true,
                "DONE",
                null));

        var stored = ArgumentCaptor.forClass(OperatorAuditEntry.class);
        verify(repository).append(stored.capture());
        assertThat(stored.getValue().at()).isEqualTo(NOW);
        assertThat(stored.getValue().actor()).isEqualTo("operator@tsolve.io.vn");
        assertThat(stored.getValue().targetId()).isEqualTo(workspaceId);
    }

    @Test
    void answers400OnANegativePageOrOnBothWorkspaceAndSignup_AC_010_7() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> service.list(null, null, null, null, null, null, -1, 50))
                .isInstanceOfSatisfying(
                        MessageCodeException.class, e -> assertThat(e.getField()).isEqualTo("page"));
        assertThatThrownBy(() -> service.list(null, null, id, id, null, null, 0, 50))
                .isInstanceOfSatisfying(
                        MessageCodeException.class, e -> assertThat(e.getField()).isEqualTo("signupId"));
        verifyNoInteractions(repository);
    }

    @Test
    void filtersBySignupOrNothingAndReadsNoRowsPastTheLastPage_AC_010_4() {
        UUID signupId = UUID.randomUUID();
        when(repository.count(any())).thenReturn(3L);

        var page = service.list(" ", "", null, signupId, null, null, 1, 50);
        service.list(null, null, null, null, null, null, 1, 50);

        verify(repository).count(new OperatorAuditQuery(null, null, AuditTargetType.SIGNUP, signupId, null, null));
        verify(repository).count(new OperatorAuditQuery(null, null, null, null, null, null));
        verify(repository, never()).find(any(), anyLong(), anyInt());
        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    @ParameterizedTest
    @CsvSource(
            value = {"NULL, WORKSPACE_SUSPENDED, DONE", "op@tsolve.io.vn, ' ', DONE", "op@tsolve.io.vn, X, NULL"},
            nullValues = "NULL")
    void recordsNothingWithoutOperatorActionOrResult_AC_010_1(String operator, String action, String result) {
        var entry =
                new OperatorAuditRecord(operator, action, null, null, null, null, null, null, null, null, result, null);

        assertThatThrownBy(() -> service.record(entry)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }
}
