package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import vn.tsolve.common.exception.CodedException;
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

    @Test
    void storesOneMarkPerTicketSourceAndIgnoresWiki_AC_008_1_E16() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null));

        verify(marks).insert(KEY, TICKET_A, RESOLVER, "INCORRECT", null, NOW);
        verify(marks).insert(KEY, TICKET_B, RESOLVER, "INCORRECT", null, NOW);
    }

    @Test
    void publishesOneEventPerTicket_AC_008_2_E16() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OTHER", "The client was already restarted."));

        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(events, org.mockito.Mockito.times(2)).publishEvent(published.capture());
        assertThat(published.getAllValues())
                .containsExactly(new SuggestionMarkedWrongEvent(TICKET_A), new SuggestionMarkedWrongEvent(TICKET_B));
        verify(marks).insert(KEY, TICKET_A, RESOLVER, "OTHER", "The client was already restarted.", NOW);
    }

    @Test
    void storesATextSentWithAnotherReasonAsGiven_AC_008_1() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OUTDATED", "Client v5 has no restart."));

        verify(marks).insert(KEY, TICKET_A, RESOLVER, "OUTDATED", "Client v5 has no restart.", NOW);
    }

    @Test
    void refusesASecondMarkByTheSameResolverWith409_AC_008_4() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);
        given(marks.markedBy(KEY, RESOLVER)).willReturn(true);

        assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)), "MSG06");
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

        assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)), "MSG06");
        verifyNoInteractions(events);
    }

    @Test
    void refusesAnIssueWithoutASuggestedSolutionWith409_AC_008_5() {
        suggestion(null, "[]");
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)), "MSG06");
        verify(marks, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void refusesAnIssueWithoutAResultWith404_AC_008_5() {
        given(marks.suggestionOf(KEY)).willReturn(Optional.empty());

        assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)), "MSG04");
        verifyNoInteractions(projectRoles);
    }

    @Test
    void refusesAMissingOrUnknownReasonWithMsg01_AC_008_5() {
        for (String reason : new String[] {null, "", "WRONG"}) {
            assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest(reason, null)), "MSG01");
        }
        verifyNoInteractions(marks, projectRoles, events);
    }

    @Test
    void refusesOtherWithoutTextWithMsg01_AC_008_5_E15() {
        for (String text : new String[] {null, "", "   "}) {
            assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OTHER", text)), "MSG01");
        }
        verifyNoInteractions(marks, projectRoles, events);
    }

    @Test
    void refusesATextOver500CharactersWithMsg02_AC_008_5_E15() {
        assertCode(
                () -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OTHER", "x".repeat(501))), "MSG02");
        verifyNoInteractions(marks, projectRoles, events);
    }

    @Test
    void acceptsATextOfExactly500Characters_AC_008_5() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OTHER", "x".repeat(500)));

        verify(marks).insert(KEY, TICKET_A, RESOLVER, "OTHER", "x".repeat(500), NOW);
    }

    @Test
    void accepts300EmojiAndRefuses501CodePoints_AC_008_5_BUG_449() {
        String emoji = "\uD83D\uDE00";
        String tooLong = emoji.repeat(501);
        assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OTHER", tooLong)), "MSG02");
        verifyNoInteractions(marks, projectRoles, events);

        String note = emoji.repeat(300);
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(true);

        service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OTHER", note));

        verify(marks).insert(KEY, TICKET_A, RESOLVER, "OTHER", note, NOW);
    }

    @Test
    void refusesACallerWhoIsNotAResolverOfTheProjectWith403_AC_008_6_E13() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);
        given(projectRoles.isResolver(RESOLVER, PROJECT)).willReturn(false);

        assertCode(() -> service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null)), "MSG08");
        verify(marks, never()).insert(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(events);
    }

    @Test
    void refusesAUserNameThatIsNotAnAccountWith403_AC_008_6() {
        suggestion("Restart the VPN client.", TWO_TICKETS_ONE_WIKI);

        assertCode(() -> service.mark("someone@example.test", KEY, new WrongMarkRequest("INCORRECT", null)), "MSG08");
        verify(marks, never()).markedBy(anyString(), any());
    }

    private static void assertCode(Runnable call, String code) {
        assertThatThrownBy(call::run)
                .isInstanceOf(CodedException.class)
                .satisfies(e -> assertThat(((CodedException) e).getCode()).isEqualTo(code));
    }
}
