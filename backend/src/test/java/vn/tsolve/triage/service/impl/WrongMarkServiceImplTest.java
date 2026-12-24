package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.review.event.SuggestionMarkedWrongEvent;
import vn.tsolve.triage.dto.WrongMarkRequest;
import vn.tsolve.triage.repository.SuggestionWrongMarkRepository;
import vn.tsolve.triage.repository.SuggestionWrongMarkRepository.IssueSuggestion;

@ExtendWith(MockitoExtension.class)
class WrongMarkServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final UUID RESOLVER = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID PROJECT = UUID.fromString("00000000-0000-4000-8000-000000000101");
    private static final UUID TICKET_A = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
    private static final UUID TICKET_B = UUID.fromString("00000000-0000-4000-8000-0000000000b2");
    private static final String KEY = "ITSUP-1";
    private static final String TWO_TICKETS_ONE_WIKI = """
            [{"type": "TICKET", "id": "%s", "similarity": 0.91},
             {"type": "WIKI", "id": "a01", "title": "VPN guide", "similarity": 0.8},
             {"type": "TICKET", "id": "%s", "similarity": 0.83}]
            """.formatted(TICKET_A, TICKET_B);

    @Mock
    private SuggestionWrongMarkRepository marks;

    @Mock
    private ProjectRoles projectRoles;

    @Mock
    private ApplicationEventPublisher events;

    private WrongMarkServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new WrongMarkServiceImpl(
                marks, projectRoles, events, new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void suggestion(String solution, String sources) {
        given(marks.suggestionOf(KEY)).willReturn(Optional.of(new IssueSuggestion(PROJECT, solution, sources)));
    }

    @ParameterizedTest
    @MethodSource("validMarks")
    void storesMarksPerTicketAndPublishesEvents_AC_008_1_AC_008_2_AC_008_5_E16_BUG_449(String reason, String text) {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest(reason, text));

        verify(marks).insert(KEY, TICKET_A, RESOLVER, reason, text, NOW);
        verify(marks).insert(KEY, TICKET_B, RESOLVER, reason, text, NOW);
        verify(marks, times(2)).insert(any(), any(), any(), any(), any(), any());
        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(events, times(2)).publishEvent(published.capture());
        assertThat(published.getAllValues())
                .containsExactly(new SuggestionMarkedWrongEvent(TICKET_A), new SuggestionMarkedWrongEvent(TICKET_B));
    }

    private static Stream<Arguments> validMarks() {
        return Stream.of(
                Arguments.of("INCORRECT", null),
                Arguments.of("OTHER", "The client was already restarted."),
                Arguments.of("OUTDATED", "Client v5 has no restart."),
                Arguments.of("OTHER", "x".repeat(500)),
                Arguments.of("OTHER", "\uD83D\uDE00".repeat(300)));
    }

    @ParameterizedTest
    @MethodSource("invalidInputs")
    void refusesInvalidInputBeforeLookup_AC_008_5_E15_BUG_449(String reason, String text, String code, String field) {
        assertThatThrownBy(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest(reason, text)))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo(code);
                    assertThat(e.getField()).isEqualTo(field);
                });
        verifyNoInteractions(marks, projectRoles, events);
    }

    private static Stream<Arguments> invalidInputs() {
        return Stream.of(
                Arguments.of(null, null, "MSG01", "reason"),
                Arguments.of("", null, "MSG01", "reason"),
                Arguments.of("WRONG", null, "MSG01", "reason"),
                Arguments.of("OTHER", null, "MSG01", "text"),
                Arguments.of("OTHER", "", "MSG01", "text"),
                Arguments.of("OTHER", "   ", "MSG01", "text"),
                Arguments.of("OTHER", "x".repeat(501), "MSG02", "text"),
                Arguments.of("OTHER", "\uD83D\uDE00".repeat(501), "MSG02", "text"));
    }

    @Test
    void refusesASecondMarkByTheSameResolverWith409_AC_008_4() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);
        given(marks.markedBy(KEY, RESOLVER)).willReturn(true);

        assertThatThrownBy(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verify(marks, never()).insert(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(events);
    }

    @Test
    void answersAUniqueKeyRaceWith409_AC_008_4_E14() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);
        willThrow(new DuplicateKeyException("uq_suggestion_wrong_mark"))
                .given(marks)
                .insert(KEY, TICKET_A, RESOLVER, "INCORRECT", null, NOW);

        assertThatThrownBy(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(events);
    }

    @ParameterizedTest
    @MethodSource("unmarkableSuggestions")
    void refusesUnmarkableSuggestionWith409_AC_008_5(String solution, String sources) {
        suggestion(solution, sources);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        assertThatThrownBy(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verify(marks, never()).markedBy(anyString(), any());
        verify(marks, never()).insert(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(events);
    }

    private static Stream<Arguments> unmarkableSuggestions() {
        return Stream.of(
                Arguments.of(null, "[]"),
                Arguments.of("Restart the VPN client.", "[{\"type\": \"WIKI\", \"id\": \"a01\", \"title\": \"VPN\"}]"));
    }

    @Test
    void refusesAnIssueWithoutAResultWith404_AC_008_5() {
        given(marks.suggestionOf(KEY)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        verifyNoInteractions(projectRoles, events);
    }

    @Test
    void refusesACallerWhoIsNotAResolverOfTheProjectWith403_AC_008_6_E13() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(false);

        assertThatThrownBy(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getCode()).isEqualTo("MSG08");
                });
        verify(marks, never()).insert(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(events);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "someone@example.test")
    void refusesAUserNameThatIsNotAnAccountWith403_AC_008_6(String user) {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);

        assertThatThrownBy(() -> service.mark(user, KEY, new WrongMarkRequest("INCORRECT", null)))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getCode()).isEqualTo("MSG08");
                });
        verifyNoInteractions(projectRoles, events);
        verify(marks, never()).markedBy(anyString(), any());
    }
}
