package vn.tsolve.review.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.review.controller.ReviewDecisionController.ApproveRequest;
import vn.tsolve.review.controller.ReviewDecisionController.AssignUpdateRequest;
import vn.tsolve.review.controller.ReviewDecisionController.DecisionResult;
import vn.tsolve.review.controller.ReviewDecisionController.RejectRequest;
import vn.tsolve.review.controller.ReviewDecisionController.RequestChangesRequest;
import vn.tsolve.review.controller.ReviewDecisionController.StillRightRequest;
import vn.tsolve.review.service.ReviewWorkspaceAccess;
import vn.tsolve.ticket.service.TicketDecisionService;
import vn.tsolve.ticket.service.TicketDecisionService.Action;

class ReviewDecisionControllerTest {

    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final UUID ASSIGNEE_ID = UUID.randomUUID();
    private static final List<UUID> TICKET_IDS = List.of(TICKET_ID);
    private static final Set<UUID> MANAGED = Set.of(PROJECT_ID);
    private static final TSolveUser PM = new TSolveUser(ACCOUNT_ID, "pm@acme.test", "PM", Set.of(Role.PROJECT_MANAGER));

    @ParameterizedTest
    @MethodSource("decisionEndpoints")
    void delegatesDecisionEndpointsToDecisionService(
            BiConsumer<TicketDecisionService, ReviewDecisionController> scenario) {
        var decisions = mock(TicketDecisionService.class);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(ACCOUNT_ID)).thenReturn(Optional.of(MANAGED));
        var controller = new ReviewDecisionController(decisions, Optional.of(access));

        scenario.accept(decisions, controller);
    }

    private static Stream<Arguments> decisionEndpoints() {
        return Stream.of(
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.decide(ACCOUNT_ID, MANAGED, TICKET_IDS, Action.APPROVED, null, true))
                            .thenReturn(2);
                    assertThat(controller.approve(PM, new ApproveRequest(TICKET_IDS, true)))
                            .isEqualTo(new DecisionResult(2));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.decide(ACCOUNT_ID, MANAGED, TICKET_IDS, Action.APPROVED, null, false))
                            .thenReturn(1);
                    assertThat(controller.approve(PM, new ApproveRequest(TICKET_IDS, null)))
                            .isEqualTo(new DecisionResult(1));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.sendBack(ACCOUNT_ID, MANAGED, TICKET_IDS)).thenReturn(3);
                    assertThat(controller.sendBack(PM, new ApproveRequest(TICKET_IDS, null)))
                            .isEqualTo(new DecisionResult(3));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.unpublish(ACCOUNT_ID, MANAGED, TICKET_IDS)).thenReturn(1);
                    assertThat(controller.unpublish(PM, new ApproveRequest(TICKET_IDS, null)))
                            .isEqualTo(new DecisionResult(1));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.republish(ACCOUNT_ID, MANAGED, TICKET_IDS)).thenReturn(1);
                    assertThat(controller.republish(PM, new ApproveRequest(TICKET_IDS, null)))
                            .isEqualTo(new DecisionResult(1));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.decide(ACCOUNT_ID, MANAGED, TICKET_IDS, Action.REJECTED, "Invalid"))
                            .thenReturn(1);
                    assertThat(controller.reject(PM, new RejectRequest(TICKET_IDS, "Invalid")))
                            .isEqualTo(new DecisionResult(1));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.decide(ACCOUNT_ID, MANAGED, TICKET_IDS, Action.CHANGES_REQUESTED, "Fix steps"))
                            .thenReturn(1);
                    assertThat(controller.requestChanges(PM, new RequestChangesRequest(TICKET_IDS, "Fix steps")))
                            .isEqualTo(new DecisionResult(1));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    when(decisions.stillRight(ACCOUNT_ID, MANAGED, TICKET_IDS, "Still valid"))
                            .thenReturn(1);
                    assertThat(controller.stillRight(PM, new StillRightRequest(TICKET_IDS, "Still valid")))
                            .isEqualTo(new DecisionResult(1));
                }),
                Arguments.of((BiConsumer<TicketDecisionService, ReviewDecisionController>) (decisions, controller) -> {
                    var response = controller.assignUpdate(PM, new AssignUpdateRequest(TICKET_ID, ASSIGNEE_ID));
                    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
                    verify(decisions).assignUpdate(ACCOUNT_ID, MANAGED, TICKET_ID, ASSIGNEE_ID);
                }));
    }

    @Test
    void rejectsNullActor() {
        var decisions = mock(TicketDecisionService.class);
        var access = mock(ReviewWorkspaceAccess.class);
        var controller = new ReviewDecisionController(decisions, Optional.of(access));

        assertThatThrownBy(() -> controller.approve(null, new ApproveRequest(TICKET_IDS, false)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Workspace Account required");

        verifyNoInteractions(decisions, access);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsUnverifiedWorkspaceAccess(boolean hasAccessBean) {
        var decisions = mock(TicketDecisionService.class);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(ACCOUNT_ID)).thenReturn(Optional.empty());
        var controller =
                new ReviewDecisionController(decisions, hasAccessBean ? Optional.of(access) : Optional.empty());

        assertThatThrownBy(() -> controller.approve(PM, new ApproveRequest(TICKET_IDS, false)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Verified Workspace access required");

        verifyNoInteractions(decisions);
    }
}
