package vn.tsolve.review.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.review.service.ReviewQueueEventService;
import vn.tsolve.review.service.ReviewWorkspaceAccess;

class ReviewQueueEventControllerTest {

    private static final UUID WORKSPACE_ID = UUID.randomUUID();
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final Set<UUID> MANAGED = Set.of(UUID.randomUUID());
    private static final TSolveUser PM = new TSolveUser(ACCOUNT_ID, "pm@acme.test", "PM", Set.of(Role.PROJECT_MANAGER));

    @Test
    void subscribesWithCurrentWorkspaceAndManagedProjects() {
        var events = mock(ReviewQueueEventService.class);
        var tenant = mock(TenantScope.class);
        var access = mock(ReviewWorkspaceAccess.class);
        var emitter = new SseEmitter(0L);
        when(access.managedProjectIds(ACCOUNT_ID)).thenReturn(Optional.of(MANAGED));
        when(tenant.currentWorkspaceId()).thenReturn(WORKSPACE_ID);
        when(events.subscribe(WORKSPACE_ID, ACCOUNT_ID, MANAGED)).thenReturn(emitter);
        var controller = new ReviewQueueEventController(events, tenant, Optional.of(access));

        assertThat(controller.stream(PM)).isSameAs(emitter);
    }

    @Test
    void rejectsNullActor() {
        var events = mock(ReviewQueueEventService.class);
        var tenant = mock(TenantScope.class);
        var access = mock(ReviewWorkspaceAccess.class);
        var controller = new ReviewQueueEventController(events, tenant, Optional.of(access));

        assertThatThrownBy(() -> controller.stream(null))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Workspace Account required");

        verifyNoInteractions(events, tenant, access);
    }

    @ParameterizedTest
    @MethodSource("deniedWorkspaceAccess")
    void rejectsUnverifiedOrEmptyManagedProjects(boolean hasAccessBean, Optional<Set<UUID>> managedProjects) {
        var events = mock(ReviewQueueEventService.class);
        var tenant = mock(TenantScope.class);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(ACCOUNT_ID)).thenReturn(managedProjects);
        var controller =
                new ReviewQueueEventController(events, tenant, hasAccessBean ? Optional.of(access) : Optional.empty());

        assertThatThrownBy(() -> controller.stream(PM))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("A managed Project in a verified Workspace is required");

        verifyNoInteractions(events, tenant);
    }

    private static Stream<Arguments> deniedWorkspaceAccess() {
        return Stream.of(
                Arguments.of(false, Optional.empty()),
                Arguments.of(true, Optional.empty()),
                Arguments.of(true, Optional.of(Set.of())));
    }
}
