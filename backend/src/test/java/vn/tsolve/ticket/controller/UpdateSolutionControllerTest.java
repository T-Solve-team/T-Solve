package vn.tsolve.ticket.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.ticket.dto.TicketDraftRequest;
import vn.tsolve.ticket.dto.TicketVersionCreated;
import vn.tsolve.ticket.service.UpdateSolutionService;

class UpdateSolutionControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
    private static final UUID TICKET_ID = UUID.fromString("00000000-0000-0000-0000-000000000020");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-0000-0000-000000000030");
    private static final TicketDraftRequest DRAFT_REQUEST =
            new TicketDraftRequest("Title", "Desc", null, "Sym", "Cause", "Steps", null, "Scope");

    private final UpdateSolutionService updates = mock(UpdateSolutionService.class);
    private final UpdateSolutionController controller = new UpdateSolutionController(updates);

    private static TSolveUser user(Role role) {
        return new TSolveUser(USER_ID, "user@example.test", "An Nguyen", Set.of(role));
    }

    @ParameterizedTest
    @CsvSource({"PROJECT_MANAGER,true", "TICKET_RESOLVER,false"})
    void startDelegatesWithManagerFlagAndReturns201_AC_013_3(Role role, boolean manager) {
        TicketVersionCreated created = new TicketVersionCreated(DRAFT_ID);
        when(updates.start(USER_ID, "An Nguyen", manager, TICKET_ID)).thenReturn(created);

        var response = controller.start(user(role), TICKET_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isEqualTo(created);
        verify(updates).start(USER_ID, "An Nguyen", manager, TICKET_ID);
    }

    @Test
    void saveDelegatesAndReturns204_AC_013_5() {
        var response = controller.save(user(Role.TICKET_RESOLVER), DRAFT_ID, DRAFT_REQUEST);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(updates).save(USER_ID, DRAFT_ID, DRAFT_REQUEST);
    }

    @Test
    void submitDelegatesAndReturns204_AC_013_6() {
        var response = controller.submit(user(Role.TICKET_RESOLVER), DRAFT_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(updates).submit(USER_ID, DRAFT_ID);
    }

    @ParameterizedTest
    @CsvSource({"PROJECT_MANAGER,true", "TICKET_RESOLVER,false"})
    void abandonDelegatesWithManagerFlagAndReturns204_AC_013_7(Role role, boolean manager) {
        var response = controller.abandon(user(role), DRAFT_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(updates).abandon(USER_ID, manager, DRAFT_ID);
    }

    static Stream<Consumer<UpdateSolutionController>> endpointsWithNullActor() {
        return Stream.of(
                c -> c.start(null, TICKET_ID),
                c -> c.save(null, DRAFT_ID, DRAFT_REQUEST),
                c -> c.submit(null, DRAFT_ID),
                c -> c.abandon(null, DRAFT_ID));
    }

    @ParameterizedTest
    @MethodSource("endpointsWithNullActor")
    void rejectsMissingActorWithoutCallingService(Consumer<UpdateSolutionController> call) {
        assertThatThrownBy(() -> call.accept(controller)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(updates);
    }
}
