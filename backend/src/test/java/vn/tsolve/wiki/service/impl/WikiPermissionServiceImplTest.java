package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.wiki.dto.GrantWikiPermissionsRequest;
import vn.tsolve.wiki.dto.WikiPermissionCandidates;
import vn.tsolve.wiki.dto.WikiSpaceSettings;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.WikiPermissionRepository;

@ExtendWith(MockitoExtension.class)
class WikiPermissionServiceImplTest {
    @Mock
    private WikiPermissionRepository permissions;

    @Mock
    private AccessRepository access;

    @Mock
    private AuditService audit;

    private WikiPermissionServiceImpl service;
    private final UUID manager = UUID.randomUUID();
    private final UUID space = UUID.randomUUID();
    private final UUID department = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID permission = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new WikiPermissionServiceImpl(permissions, access, audit);
    }

    private void managed() {
        when(permissions.findActiveSpace(space)).thenReturn(Optional.of(1L));
        when(access.managesSpace(manager, 1L)).thenReturn(true);
    }

    @Test
    void readsSettingsAndCandidatesOnlyAfterManagerCheck_AC_006_1_AC_006_2() {
        managed();
        var settings = new WikiSpaceSettings(
                space,
                "Wiki",
                "Support",
                List.of("Manager"),
                new WikiSpaceSettings.OwnDepartment(department, "Support", true),
                List.of(),
                List.of(),
                null);
        var candidates = new WikiPermissionCandidates(List.of(), List.of());
        when(permissions.getSettings(1L)).thenReturn(settings);
        when(permissions.listCandidates(1L)).thenReturn(candidates);

        assertThat(service.getSettings(manager, space)).isEqualTo(settings);
        assertThat(service.listCandidates(manager, space)).isEqualTo(candidates);
    }

    @ParameterizedTest
    @CsvSource({"1, 0", "0, 1"})
    void storesDistinctIdsAndAuditsOnlyNewPermissions_AC_006_3_AC_006_9(int newDepartment, int newUser) {
        managed();
        when(permissions.findActiveDepartment(1L, department)).thenReturn(Optional.of(2L));
        when(permissions.isActiveUser(user)).thenReturn(true);
        when(permissions.insertDepartment(eq(1L), eq(2L), eq(manager), any())).thenReturn(newDepartment);
        when(permissions.insertUser(eq(1L), eq(user), eq(manager), any())).thenReturn(newUser);
        service.grant(
                manager, space, new GrantWikiPermissionsRequest(List.of(department, department), List.of(user, user)));
        verify(permissions).insertDepartment(eq(1L), eq(2L), eq(manager), any());
        verify(permissions).insertUser(eq(1L), eq(user), eq(manager), any());
        verify(audit, times(newDepartment))
                .record(AuditAction.PERMISSION_CHANGE, "WIKI_SPACE", space, grant("DEPARTMENT", department));
        verify(audit, times(newUser)).record(AuditAction.PERMISSION_CHANGE, "WIKI_SPACE", space, grant("USER", user));
    }

    @Test
    void grantsUsersWhenNoDepartmentIsSelected_AC_006_3() {
        managed();
        when(permissions.isActiveUser(user)).thenReturn(true);
        when(permissions.insertUser(eq(1L), eq(user), eq(manager), any())).thenReturn(1);

        service.grant(manager, space, new GrantWikiPermissionsRequest(List.of(), List.of(user)));

        verify(audit).record(AuditAction.PERMISSION_CHANGE, "WIKI_SPACE", space, grant("USER", user));
    }

    @Test
    void rejectsEmptySelectionOnGrantees_AC_006_4() {
        managed();
        assertThatThrownBy(() -> service.grant(manager, space, new GrantWikiPermissionsRequest(List.of(), List.of())))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, error -> {
                    assertThat(error.getStatus().value()).isEqualTo(400);
                    assertThat(error.getCode()).isEqualTo("MSG01");
                    assertThat(error.getField()).isEqualTo("grantees");
                    assertThat(error.getParams()).containsEntry("field_name", "grantees");
                });
        verifyNoWrites();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void validatesEntireBatchBeforeAnyInsert_AC_006_5(boolean knownDepartment) {
        managed();
        when(permissions.findActiveDepartment(1L, department))
                .thenReturn(Optional.of(2L).filter(found -> knownDepartment));
        // One fault per row, so the other check cannot hide a missing rejection.
        lenient().when(permissions.isActiveUser(user)).thenReturn(!knownDepartment);
        assertThatThrownBy(() -> service.grant(
                        manager, space, new GrantWikiPermissionsRequest(List.of(department), List.of(user))))
                .isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG04"));
        verifyNoWrites();
    }

    @Test
    void revokesAndAuditsExactGrantee_AC_006_6_AC_006_9() {
        managed();
        when(permissions.findPermission(permission))
                .thenReturn(Optional.of(new WikiPermissionRepository.Permission(space, "USER", user)));
        when(permissions.deletePermission(permission)).thenReturn(1);
        service.revoke(manager, permission);
        verify(audit)
                .record(
                        AuditAction.PERMISSION_CHANGE,
                        "WIKI_SPACE",
                        space,
                        Map.of("operation", "REVOKE", "granteeType", "USER", "granteeId", user));
    }

    /** Unknown permission, one outside the caller's Spaces, and one another request revoked first. */
    @ParameterizedTest
    @CsvSource({"false, false, 0, 0", "true, false, 1, 0", "true, true, 1, 1"})
    void hidesUnknownForeignOrAlreadyRevokedPermission_AC_006_7_AC_006_9(
            boolean found, boolean manages, int accessChecks, int deletes) {
        lenient()
                .when(permissions.findPermission(permission))
                .thenReturn(Optional.of(new WikiPermissionRepository.Permission(space, "USER", user))
                        .filter(value -> found));
        lenient().when(permissions.findActiveSpace(space)).thenReturn(Optional.of(1L));
        lenient().when(access.managesSpace(manager, 1L)).thenReturn(manages);
        lenient().when(permissions.deletePermission(permission)).thenReturn(0);

        assertThatThrownBy(() -> service.revoke(manager, permission)).isInstanceOf(NotFoundException.class);

        verify(access, times(accessChecks)).managesSpace(any(), anyLong());
        verify(permissions, times(deletes)).deletePermission(permission);
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @MethodSource("spaceOperations")
    void deniesCurrentNonManager_AC_006_8(Consumer<WikiPermissionServiceImplTest> operation) {
        when(permissions.findActiveSpace(space)).thenReturn(Optional.of(1L));
        when(access.managesSpace(manager, 1L)).thenReturn(false);
        assertThatThrownBy(() -> operation.accept(this)).isInstanceOf(AccessDeniedException.class);
        verify(permissions, never()).getSettings(anyLong());
        verify(permissions, never()).listCandidates(anyLong());
        verifyNoWrites();
    }

    @ParameterizedTest
    @MethodSource("spaceOperations")
    void rejectsUnknownHiddenOrDeletedDepartmentSpace_AC_006_8(Consumer<WikiPermissionServiceImplTest> operation) {
        when(permissions.findActiveSpace(space)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> operation.accept(this)).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(access);
        verifyNoWrites();
    }

    private static Stream<Consumer<WikiPermissionServiceImplTest>> spaceOperations() {
        return Stream.of(
                t -> t.service.getSettings(t.manager, t.space),
                t -> t.service.listCandidates(t.manager, t.space),
                t -> t.service.grant(
                        t.manager, t.space, new GrantWikiPermissionsRequest(List.of(t.department), List.of())));
    }

    private static Map<String, Object> grant(String type, UUID grantee) {
        return Map.of("operation", "GRANT", "granteeType", type, "granteeId", grantee);
    }

    private void verifyNoWrites() {
        verify(permissions, never()).insertDepartment(anyLong(), anyLong(), any(), any());
        verify(permissions, never()).insertUser(anyLong(), any(), any(), any());
        verifyNoInteractions(audit);
    }
}
