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
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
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
    private final OperatorAuditMapper mapper = Mappers.getMapper(OperatorAuditMapper.class);
    private final OperatorAuditServiceImpl service =
            new OperatorAuditServiceImpl(repository, mapper, Clock.fixed(NOW, ZoneOffset.UTC));

    static Stream<Arguments> invalidListParameters() {
        UUID id = UUID.randomUUID();
        return Stream.of(
                Arguments.of(null, null, null, null, 0, 51, OperatorAuditServiceImpl.MSG_BAD_PARAMETER, "size"),
                Arguments.of(null, null, null, null, 0, 0, OperatorAuditServiceImpl.MSG_BAD_PARAMETER, "size"),
                Arguments.of(null, null, null, null, -1, 50, OperatorAuditServiceImpl.MSG_BAD_PARAMETER, "page"),
                Arguments.of(null, null, NOW, NOW.minusSeconds(1), 0, 50, OperatorAuditServiceImpl.MSG_BAD_RANGE, "to"),
                Arguments.of(id, id, null, null, 0, 50, OperatorAuditServiceImpl.MSG_BAD_PARAMETER, "signupId"));
    }

    @ParameterizedTest
    @MethodSource("invalidListParameters")
    void answers400OnInvalidListParametersAndListsNothing_AC_010_7(
            UUID workspaceId, UUID signupId, Instant from, Instant to, int page, int size, String code, String field) {
        assertThatThrownBy(() -> service.list(null, null, workspaceId, signupId, from, to, page, size))
                .isInstanceOfSatisfying(MessageCodeException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(400);
                    assertThat(e.getCode()).isEqualTo(code);
                    assertThat(e.getField()).isEqualTo(field);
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
        assertThat(page.getContent()).singleElement().satisfies(row -> {
            assertThat(row.actor()).isEqualTo("ops-script:deploy");
            assertThat(row.action()).isEqualTo("suspend");
            assertThat(row.targetType()).isEqualTo("WORKSPACE");
        });
    }

    @Test
    void filtersByOpenEndedFromAndMapsNullTargetType_AC_010_4() {
        var entry = new OperatorAuditEntry(
                UUID.randomUUID(),
                NOW,
                "ops-script:deploy",
                "restore",
                null,
                null,
                null,
                "gone",
                null,
                null,
                null,
                null,
                "DONE",
                null);
        when(repository.count(any())).thenReturn(1L);
        when(repository.find(any(), eq(0L), eq(50))).thenReturn(List.of(entry));

        var page = service.list(null, null, null, null, NOW.minusSeconds(60), null, 0, 50);

        verify(repository).count(new OperatorAuditQuery(null, null, null, null, NOW.minusSeconds(60), null));
        assertThat(page.getContent()).singleElement().satisfies(row -> {
            assertThat(row.targetType()).isNull();
            assertThat(row.siteName()).isEqualTo("gone");
        });
        assertThat(mapper.toResponse(null)).isNull();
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
            value = {"NULL, WORKSPACE_SUSPENDED, DONE", "op@tsolve.io.vn, ' ', DONE"},
            nullValues = "NULL")
    void recordsNothingWithoutOperatorActionOrResult_AC_010_1(String operator, String action, String result) {
        var entry =
                new OperatorAuditRecord(operator, action, null, null, null, null, null, null, null, null, result, null);

        assertThatThrownBy(() -> service.record(entry)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }
}
