package vn.tsolve.review.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.ToIntBiFunction;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.util.LinkedMultiValueMap;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.controller.ReviewReadController.TicketIdList;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.ReviewWorkspaceAccess;
import vn.tsolve.ticket.dto.TicketReviewView.Detail;
import vn.tsolve.ticket.dto.TicketReviewView.HistoryFilter;
import vn.tsolve.ticket.dto.TicketReviewView.NeedsUpdateAssignee;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;
import vn.tsolve.ticket.service.TicketReviewReadService;

class ReviewReadControllerTest {

    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID DEPARTMENT_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final Instant SINCE = Instant.parse("2026-12-01T00:00:00Z");
    private static final TSolveUser PM = new TSolveUser(ACCOUNT_ID, "pm@acme.test", "PM", Set.of(Role.PROJECT_MANAGER));
    private static final Map<UUID, ProjectAccess> READABLE =
            Map.of(PROJECT_ID, new ProjectAccess(new Project(PROJECT_ID, "OPS"), DEPARTMENT_ID, true));
    private static final Set<UUID> MANAGED = Set.of(PROJECT_ID);

    @ParameterizedTest
    @MethodSource("readEndpoints")
    void delegatesReadEndpointsToReadService(BiConsumer<TicketReviewReadService, ReviewReadController> scenario) {
        var reads = mock(TicketReviewReadService.class);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.readableProjects(ACCOUNT_ID)).thenReturn(Optional.of(READABLE));
        when(access.managedProjectIds(ACCOUNT_ID)).thenReturn(Optional.of(MANAGED));
        var controller = new ReviewReadController(reads, Optional.of(access));

        scenario.accept(reads, controller);
    }

    private static Stream<Arguments> readEndpoints() {
        var sortParams = new LinkedMultiValueMap<>(Map.of("sort", List.of("title,asc")));
        return Stream.of(
                Arguments.of((BiConsumer<TicketReviewReadService, ReviewReadController>) (reads, controller) -> {
                    when(reads.queue(READABLE, DEPARTMENT_ID, PageRequest.of(1, 10), List.of("title,asc")))
                            .thenReturn(Page.empty());
                    var result = controller.queue(PM, DEPARTMENT_ID, 1, 10, sortParams);
                    assertThat(result.getContent()).isEmpty();
                    verify(reads).queue(READABLE, DEPARTMENT_ID, PageRequest.of(1, 10), List.of("title,asc"));
                }),
                Arguments.of((BiConsumer<TicketReviewReadService, ReviewReadController>) (reads, controller) -> {
                    when(reads.eligibleIds(READABLE, DEPARTMENT_ID)).thenReturn(List.of(TICKET_ID));
                    assertThat(controller.eligibleIds(PM, DEPARTMENT_ID))
                            .isEqualTo(new TicketIdList(List.of(TICKET_ID)));
                }),
                Arguments.of((BiConsumer<TicketReviewReadService, ReviewReadController>) (reads, controller) -> {
                    when(reads.expired(READABLE, DEPARTMENT_ID, 0, 20, List.of("title,asc")))
                            .thenReturn(Page.empty());
                    var result = controller.expired(PM, DEPARTMENT_ID, 0, 20, sortParams);
                    assertThat(result.getContent()).isEmpty();
                    verify(reads).expired(READABLE, DEPARTMENT_ID, 0, 20, List.of("title,asc"));
                }),
                Arguments.of((BiConsumer<TicketReviewReadService, ReviewReadController>) (reads, controller) -> {
                    when(reads.expiredIds(READABLE, DEPARTMENT_ID)).thenReturn(List.of(TICKET_ID));
                    assertThat(controller.expiredIds(PM, DEPARTMENT_ID))
                            .isEqualTo(new TicketIdList(List.of(TICKET_ID)));
                }),
                Arguments.of((BiConsumer<TicketReviewReadService, ReviewReadController>) (reads, controller) -> {
                    var assignees = List.of(new NeedsUpdateAssignee(UUID.randomUUID(), "Jane", "jane@acme.test"));
                    when(reads.needsUpdateAssignees(MANAGED, TICKET_ID)).thenReturn(assignees);
                    assertThat(controller.needsUpdateAssignees(PM, TICKET_ID)).isEqualTo(assignees);
                }),
                Arguments.of((BiConsumer<TicketReviewReadService, ReviewReadController>) (reads, controller) -> {
                    var expectedFilter = new HistoryFilter(
                            DEPARTMENT_ID, "APPROVED", "2026-11-01", "2026-11-30", 0, 20, List.of("title,asc"));
                    when(reads.history(READABLE, expectedFilter)).thenReturn(Page.empty());
                    var result = controller.history(
                            PM, DEPARTMENT_ID, "APPROVED", "2026-11-01", "2026-11-30", 0, 20, sortParams);
                    assertThat(result.getContent()).isEmpty();
                    verify(reads).history(READABLE, expectedFilter);
                }),
                Arguments.of((BiConsumer<TicketReviewReadService, ReviewReadController>) (reads, controller) -> {
                    var detail = new Detail(
                            TICKET_ID,
                            "OPS-1",
                            "Title",
                            "Desc",
                            null,
                            null,
                            null,
                            null,
                            "SOLUTION_FORM",
                            "PENDING_REVIEW",
                            "DEPARTMENT",
                            null,
                            null,
                            "Author",
                            null,
                            null,
                            List.of(),
                            null,
                            null,
                            true,
                            List.of(),
                            1,
                            null,
                            null,
                            List.of(),
                            0L);
                    when(reads.detail(READABLE, ACCOUNT_ID, true, TICKET_ID)).thenReturn(detail);
                    assertThat(controller.detail(PM, TICKET_ID)).isSameAs(detail);
                }));
    }

    @ParameterizedTest
    @MethodSource("needsUpdateCallbackCases")
    void needsUpdateResolvesWrongDaysAndWrongMarkCountCallbacks(
            ControllerFactory factory, int expectedWrongDays, int expectedWrongMarks) {
        var reads = mock(TicketReviewReadService.class);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.readableProjects(ACCOUNT_ID)).thenReturn(Optional.of(READABLE));
        when(reads.needsUpdate(eq(READABLE), eq(DEPARTMENT_ID), eq(0), eq(20), eq(List.of()), any(), any()))
                .thenAnswer(invocation -> {
                    ToIntFunction<UUID> wrongDaysFn = invocation.getArgument(5);
                    ToIntBiFunction<UUID, Instant> wrongMarksFn = invocation.getArgument(6);
                    assertThat(wrongDaysFn.applyAsInt(PROJECT_ID)).isEqualTo(expectedWrongDays);
                    assertThat(wrongMarksFn.applyAsInt(TICKET_ID, SINCE)).isEqualTo(expectedWrongMarks);
                    return Page.empty();
                });
        var controller = factory.create(reads, access);

        var result = controller.needsUpdate(PM, DEPARTMENT_ID, 0, 20, new LinkedMultiValueMap<>());

        assertThat(result.getContent()).isEmpty();
        verify(reads).needsUpdate(eq(READABLE), eq(DEPARTMENT_ID), eq(0), eq(20), eq(List.of()), any(), any());
    }

    @FunctionalInterface
    private interface ControllerFactory {
        ReviewReadController create(TicketReviewReadService reads, ReviewWorkspaceAccess access);
    }

    private static Stream<Arguments> needsUpdateCallbackCases() {
        var defaults = Optional.of(new NeedsUpdateDefaults(new BigDecimal("0.5"), 5, 2, 14));
        return Stream.of(
                Arguments.of(
                        (ControllerFactory) (reads, access) -> new ReviewReadController(reads, Optional.of(access)),
                        30,
                        0),
                Arguments.of(
                        (ControllerFactory) (reads, access) -> new ReviewReadController(
                                reads,
                                Optional.of(access),
                                Optional.of(projectId -> null),
                                defaults,
                                Optional.of((t, s) -> Set.of(UUID.randomUUID(), UUID.randomUUID()))),
                        14,
                        2),
                Arguments.of(
                        (ControllerFactory) (reads, access) -> new ReviewReadController(
                                reads,
                                Optional.of(access),
                                Optional.of(projectId -> ProjectThresholds.EMPTY),
                                defaults,
                                Optional.of((t, s) -> Set.of())),
                        14,
                        0),
                Arguments.of(
                        (ControllerFactory) (reads, access) -> new ReviewReadController(
                                reads,
                                Optional.of(access),
                                Optional.of(projectId -> new ProjectThresholds(
                                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(7))),
                                defaults,
                                Optional.of((t, s) -> Set.of(UUID.randomUUID()))),
                        7,
                        1));
    }

    @ParameterizedTest
    @MethodSource("nullActorCalls")
    void rejectsNullActor(Consumer<ReviewReadController> call) {
        var reads = mock(TicketReviewReadService.class);
        var access = mock(ReviewWorkspaceAccess.class);
        var controller = new ReviewReadController(reads, Optional.of(access));

        assertThatThrownBy(() -> call.accept(controller))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Workspace Account required");

        verifyNoInteractions(reads, access);
    }

    private static Stream<Arguments> nullActorCalls() {
        return Stream.of(
                Arguments.of((Consumer<ReviewReadController>)
                        controller -> controller.queue(null, null, 0, 20, new LinkedMultiValueMap<>())),
                Arguments.of((Consumer<ReviewReadController>)
                        controller -> controller.needsUpdateAssignees(null, TICKET_ID)));
    }

    @ParameterizedTest
    @MethodSource("unverifiedWorkspaceCalls")
    void rejectsUnverifiedWorkspaceAccess(boolean hasAccessBean, Consumer<ReviewReadController> call) {
        var reads = mock(TicketReviewReadService.class);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.readableProjects(ACCOUNT_ID)).thenReturn(Optional.empty());
        when(access.managedProjectIds(ACCOUNT_ID)).thenReturn(Optional.empty());
        var controller = new ReviewReadController(reads, hasAccessBean ? Optional.of(access) : Optional.empty());

        assertThatThrownBy(() -> call.accept(controller))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Verified Workspace access required");

        verifyNoInteractions(reads);
    }

    private static Stream<Arguments> unverifiedWorkspaceCalls() {
        Consumer<ReviewReadController> queueCall =
                controller -> controller.queue(PM, null, 0, 20, new LinkedMultiValueMap<>());
        Consumer<ReviewReadController> assigneesCall = controller -> controller.needsUpdateAssignees(PM, TICKET_ID);
        return Stream.of(
                Arguments.of(false, queueCall),
                Arguments.of(true, queueCall),
                Arguments.of(false, assigneesCall),
                Arguments.of(true, assigneesCall));
    }
}
