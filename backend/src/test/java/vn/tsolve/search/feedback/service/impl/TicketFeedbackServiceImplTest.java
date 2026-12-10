package vn.tsolve.search.feedback.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.search.feedback.dto.TicketFeedbackRequest;
import vn.tsolve.search.feedback.event.TicketFeedbackChangedEvent;
import vn.tsolve.search.feedback.repository.FeedbackTicketRepository;
import vn.tsolve.search.feedback.repository.TicketFeedbackRepository;
import vn.tsolve.search.scope.entity.SearchTicket;
import vn.tsolve.search.scope.service.VisibleScope;

class TicketFeedbackServiceImplTest {
    private static final UUID WRITER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    private final FeedbackTicketRepository tickets = mock(FeedbackTicketRepository.class);
    private final TicketFeedbackRepository feedback = mock(TicketFeedbackRepository.class);
    private final VisibleScope visibleScope = mock(VisibleScope.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final TicketFeedbackServiceImpl service =
            new TicketFeedbackServiceImpl(tickets, feedback, visibleScope, events);
    private final TSolveUser user =
            new TSolveUser(UUID.randomUUID(), "resolver@example.test", "Resolver", Set.of(Role.TICKET_RESOLVER));
    private final UUID publicId = UUID.randomUUID();
    private final UUID internalId = new UUID(0, 42);

    @ParameterizedTest
    @MethodSource("validFeedback")
    void storesRatingTrimmedCommentAndWebChannel_AC_008_1(boolean isHelpful, String comment, String storedComment) {
        publishedTicket();

        service.give(user, publicId, new TicketFeedbackRequest(isHelpful, comment));

        verify(feedback).upsert(internalId, user.id(), isHelpful ? "HELPFUL" : "NOT_HELPFUL", storedComment, "WEB");
    }

    @Test
    void storesFeedbackOnPublishedCompanySolutionWithoutMembership_AC_008_1() {
        when(publishedTicket().getSolutionScope()).thenReturn("COMPANY");
        when(visibleScope.of(user)).thenReturn(VisibleScope.Scope.empty());

        service.give(user, publicId, new TicketFeedbackRequest(true, null));

        verify(feedback).upsert(internalId, user.id(), "HELPFUL", null, "WEB");
    }

    @Test
    void storesFeedbackOnPublishedProjectSolutionForProjectMember_AC_008_1() {
        SearchTicket ticket = publishedTicket();
        when(ticket.getSolutionScope()).thenReturn("PROJECT");
        when(ticket.getProjectId()).thenReturn(7L);
        when(visibleScope.of(user))
                .thenReturn(new VisibleScope.Scope(Set.of(), Set.of(), Set.of(7L), Optional.empty()));

        service.give(user, publicId, new TicketFeedbackRequest(true, null));

        verify(feedback).upsert(internalId, user.id(), "HELPFUL", null, "WEB");
    }

    @Test
    void storesFeedbackByInternalTicketIdAndPublishesPublicId_BUG_442() {
        SearchTicket ticket = publishedTicket();
        when(tickets.findByPublicId(internalId)).thenReturn(Optional.empty());
        when(tickets.findById(internalId)).thenReturn(Optional.of(ticket));

        service.give(user, internalId, new TicketFeedbackRequest(true, null));

        verify(feedback).upsert(internalId, user.id(), "HELPFUL", null, "WEB");
        verify(events).publishEvent(new TicketFeedbackChangedEvent(publicId));
    }

    @Test
    void publishesOnePublicIdEventAfterUpsert_AC_014_1() {
        publishedTicket();

        service.give(user, publicId, new TicketFeedbackRequest(true, null));

        var order = inOrder(feedback, events);
        order.verify(feedback).upsert(internalId, user.id(), "HELPFUL", null, "WEB");
        order.verify(events).publishEvent(new TicketFeedbackChangedEvent(publicId));
        verifyNoMoreInteractions(events);
    }

    @Test
    void publishesNothingWhenUpsertFails_AC_014_2() {
        publishedTicket();
        var failure = new DataIntegrityViolationException("Feedback write failed");
        doThrow(failure).when(feedback).upsert(internalId, user.id(), "HELPFUL", null, "WEB");

        assertThatThrownBy(() -> service.give(user, publicId, new TicketFeedbackRequest(true, null)))
                .isSameAs(failure);
        verifyNoInteractions(events);
    }

    private SearchTicket publishedTicket() {
        SearchTicket ticket = mock(SearchTicket.class);
        when(visibleScope.of(user))
                .thenReturn(new VisibleScope.Scope(Set.of(1L), Set.of(), Set.of(), Optional.empty()));
        when(tickets.findByPublicId(publicId)).thenReturn(Optional.of(ticket));
        when(ticket.getStatus()).thenReturn("PUBLISHED");
        when(ticket.getDepartmentStatus()).thenReturn("ACTIVE");
        when(ticket.getSolutionScope()).thenReturn("DEPARTMENT");
        when(ticket.getDepartmentId()).thenReturn(1L);
        when(ticket.getId()).thenReturn(internalId);
        when(ticket.getPublicId()).thenReturn(publicId);
        return ticket;
    }

    static Stream<Arguments> validFeedback() {
        return Stream.of(
                Arguments.of(true, "  Useful solution \n", "Useful solution"),
                Arguments.of(false, "  Needs detail  ", "Needs detail"),
                Arguments.of(true, null, null),
                Arguments.of(false, "", null),
                Arguments.of(true, " \t\r\n ", null),
                Arguments.of(true, "x".repeat(500), "x".repeat(500)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "empty",
                "missing",
                "unpublished",
                "needsUpdate",
                "deleted",
                "outside",
                "managedOnly",
                "writerOnly",
                "nonMember"
            })
    void answers404WithoutPublishingForIneligibleTicket_AC_014_2_AC_008_3(String scenario) {
        VisibleScope.Scope scope =
                switch (scenario) {
                    case "empty" -> VisibleScope.Scope.empty();
                    case "managedOnly" -> new VisibleScope.Scope(Set.of(), Set.of(7L), Set.of(7L), Optional.empty());
                    case "writerOnly" -> new VisibleScope.Scope(Set.of(), Set.of(), Set.of(), Optional.of(WRITER_ID));
                    default -> new VisibleScope.Scope(Set.of(1L), Set.of(7L), Set.of(7L), Optional.of(WRITER_ID));
                };
        when(visibleScope.of(user)).thenReturn(scope);
        if ("missing".equals(scenario)) {
            when(tickets.findByPublicId(publicId)).thenReturn(Optional.empty());
        } else {
            SearchTicket ticket = mock(SearchTicket.class);
            when(tickets.findByPublicId(publicId)).thenReturn(Optional.of(ticket));
            when(ticket.getStatus())
                    .thenReturn(
                            switch (scenario) {
                                case "unpublished" -> "UNPUBLISHED";
                                case "needsUpdate" -> "NEEDS_UPDATE";
                                default -> "PUBLISHED";
                            });
            when(ticket.getDepartmentStatus()).thenReturn("deleted".equals(scenario) ? "DELETED" : "ACTIVE");
            when(ticket.getDepartmentId()).thenReturn("outside".equals(scenario) ? 2L : 1L);
            when(ticket.getProjectId()).thenReturn(8L);
            when(ticket.getSolutionScope())
                    .thenReturn(
                            switch (scenario) {
                                case "needsUpdate", "deleted" -> "COMPANY";
                                case "nonMember" -> "PROJECT";
                                default -> "DEPARTMENT";
                            });
        }

        assertThatThrownBy(() -> service.give(user, publicId, new TicketFeedbackRequest(true, "comment")))
                .isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG04"));
        verifyNoInteractions(feedback, events);
    }
}
