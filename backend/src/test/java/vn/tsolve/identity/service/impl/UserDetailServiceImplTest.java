package vn.tsolve.identity.service.impl;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.SpaceRefResponse;
import vn.tsolve.identity.dto.UserAccountResponse;
import vn.tsolve.identity.dto.UserDetailResponse;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse.ProjectOption;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse.SpaceOption;
import vn.tsolve.identity.dto.UserProjectResponse;
import vn.tsolve.identity.repository.UserDetailRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.signin.port.TenantScope;

class UserDetailServiceImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();
    private static final UUID CALLER = UUID.randomUUID();

    private TenantScope scope;
    private UserDetailRepository repository;
    private UserRoleUpdateRepository responsibilities;
    private UserDetailServiceImpl service;

    @BeforeEach
    void setUp() {
        scope = mock(TenantScope.class);
        repository = mock(UserDetailRepository.class);
        responsibilities = mock(UserRoleUpdateRepository.class);
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        service = new UserDetailServiceImpl(scope, repository, responsibilities);
    }

    private static UserAccountResponse account(UUID id) {
        return new UserAccountResponse(
                id,
                "Target",
                "target@acme.test",
                List.of(Role.EMPLOYEE),
                null,
                AccountStatus.ACTIVE,
                null,
                AccountSource.T_SOLVE,
                null,
                false,
                false);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void getDetailAssemblesAccountResponsibilitiesAndSelfFlag(boolean isSelf) {
        UUID projectId = UUID.randomUUID();
        UUID spaceId = UUID.randomUUID();
        var project = new UserProjectResponse(
                projectId, "SUP", new DepartmentRefResponse(UUID.randomUUID(), "Support"), true, TARGET);
        var space = new SpaceRefResponse(spaceId, "Wiki");
        when(repository.account(TARGET)).thenReturn(Optional.of(account(TARGET)));
        when(repository.ticketResolverProjectIds(TARGET)).thenReturn(List.of(projectId));
        when(repository.projects(TARGET)).thenReturn(List.of(project));
        when(repository.managedSpaces(TARGET)).thenReturn(List.of(space));
        var caller = new TSolveUser(isSelf ? TARGET : CALLER, "caller@acme.test", "Caller", Set.of(Role.ADMIN));

        UserDetailResponse detail = service.getDetail(TARGET, caller);

        assertThat(detail.id()).isEqualTo(TARGET);
        assertThat(detail.isCurrentUser()).isEqualTo(isSelf);
        assertThat(detail.ticketResolverProjectIds()).containsExactly(projectId);
        assertThat(detail.projects()).containsExactly(project);
        assertThat(detail.managedSpaces()).containsExactly(space);
    }

    @Test
    void getHandoverOptionsKeepsOnlySoleManagedSpaces() {
        UUID soleId = UUID.randomUUID();
        UUID sharedId = UUID.randomUUID();
        var projectOption =
                new ProjectOption(new UserProjectResponse(UUID.randomUUID(), "SUP", null, true, TARGET), List.of());
        var soleSpace = new SpaceOption(new SpaceRefResponse(soleId, "Sole"), List.of());
        var sharedSpace = new SpaceOption(new SpaceRefResponse(sharedId, "Shared"), List.of());
        when(repository.account(TARGET)).thenReturn(Optional.of(account(TARGET)));
        when(repository.handoverOptions(TARGET))
                .thenReturn(new UserHandoverOptionsResponse(List.of(projectOption), List.of(soleSpace, sharedSpace)));
        when(responsibilities.soleManagedSpaces(TARGET, List.of(soleId, sharedId)))
                .thenReturn(List.of(soleId));
        var caller = new TSolveUser(CALLER, "caller@acme.test", "Caller", Set.of(Role.ADMIN));

        UserHandoverOptionsResponse options = service.getHandoverOptions(TARGET, caller);

        assertThat(options.projects()).containsExactly(projectOption);
        assertThat(options.spaces()).containsExactly(soleSpace);
    }

    @Test
    void throwsMsg04WhenAccountIsMissing() {
        when(repository.account(TARGET)).thenReturn(Optional.empty());
        var caller = new TSolveUser(CALLER, "caller@acme.test", "Caller", Set.of(Role.ADMIN));

        assertThatThrownBy(() -> service.getDetail(TARGET, caller))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        assertThatThrownBy(() -> service.getHandoverOptions(TARGET, caller))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        verify(scope, org.mockito.Mockito.times(2)).currentWorkspaceId();
        verifyNoInteractions(responsibilities);
    }
}
