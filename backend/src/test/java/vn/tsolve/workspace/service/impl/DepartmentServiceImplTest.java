package vn.tsolve.workspace.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.tracker.dto.ChatbotProjectCheck;
import vn.tsolve.tracker.service.TrackerProjectService;
import vn.tsolve.workspace.dto.CreateDepartmentRequest;
import vn.tsolve.workspace.dto.DepartmentProjectOptionResponse;
import vn.tsolve.workspace.dto.UpdateDepartmentRequest;
import vn.tsolve.workspace.repository.DepartmentRepository;
import vn.tsolve.workspace.repository.DepartmentRepository.Current;
import vn.tsolve.workspace.repository.DepartmentRepository.ProjectOption;

@ExtendWith(MockitoExtension.class)
class DepartmentServiceImplTest {
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-0000000000d1");
    private static final UUID OPS_ID = UUID.fromString("00000000-0000-4000-8000-0000000000e1");
    private static final UUID SUP_ID = UUID.fromString("00000000-0000-4000-8000-0000000000e2");
    private static final ProjectOption OPS = new ProjectOption(7L, OPS_ID, "OPS");
    private static final ProjectOption SUP = new ProjectOption(8L, SUP_ID, "SUP");

    @Mock
    private DepartmentRepository repository;

    @Mock
    private AuditService audit;

    @Mock
    private TenantScope scope;

    @Mock
    private TrackerProjectService tracker;

    // No stubs: a null TransactionStatus is enough for TransactionTemplate over a mock manager.
    @Mock
    private PlatformTransactionManager transactions;

    private DepartmentServiceImpl service;

    @BeforeEach
    void setup() {
        service = new DepartmentServiceImpl(repository, audit, scope, tracker, transactions);
    }

    private static Current current(String name) {
        return new Current(42L, name, null, null);
    }

    private static Current withDefault(ProjectOption project) {
        return new Current(42L, "IT", project.projectId(), project.jiraProjectKey());
    }

    /** The department row as both the pre-read and the locked read see it. */
    private void stored(Current row) {
        when(repository.findActive(ID)).thenReturn(Optional.of(row));
        when(repository.lockActive(ID)).thenReturn(Optional.of(row));
    }

    private static UpdateDepartmentRequest request(String name) {
        return new UpdateDepartmentRequest(name, null);
    }

    private static TransactionDefinition writeTransaction() {
        return argThat(definition -> definition != null && !definition.isReadOnly());
    }

    @Test
    void stripsNameCreatesSpaceAndRecordsCreation_AC_001_1_AC_001_3() {
        UUID departmentId = UUID.randomUUID();
        UUID spaceId = UUID.randomUUID();
        when(repository.insertDepartment("IT Support"))
                .thenReturn(Optional.of(new DepartmentRepository.Created(42L, departmentId)));
        when(repository.insertSpace(42L, "IT Support")).thenReturn(spaceId);

        var result = service.create(new CreateDepartmentRequest("  IT Support  "));

        verify(repository).insertDepartment("IT Support");
        verify(repository).insertSpace(42L, "IT Support");
        assertThat(result.departmentId()).isEqualTo(departmentId);
        assertThat(result.name()).isEqualTo("IT Support");
        verify(audit)
                .record(
                        AuditAction.DEPARTMENT_CHANGE,
                        "DEPARTMENT",
                        departmentId,
                        Map.of("operation", "CREATE", "name", "IT Support", "spaceId", spaceId));
        verifyNoMoreInteractions(audit);
    }

    @Test
    void refusesDuplicateWithoutSpaceOrAudit_AC_001_7() {
        when(repository.insertDepartment("IT Support")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(new CreateDepartmentRequest("IT Support")))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG43");
                    assertThat(error.getField()).isEqualTo("name");
                });
        verify(repository, never()).insertSpace(anyLong(), anyString());
        verifyNoInteractions(audit);
    }

    @Test
    void propagatesSpaceFailureWithoutAudit_AC_001_11() {
        when(repository.insertDepartment("IT Support"))
                .thenReturn(Optional.of(new DepartmentRepository.Created(42L, UUID.randomUUID())));
        var failure = new IllegalStateException("space insert failed");
        when(repository.insertSpace(42L, "IT Support")).thenThrow(failure);

        assertThatThrownBy(() -> service.create(new CreateDepartmentRequest("IT Support")))
                .isSameAs(failure);
        verifyNoInteractions(audit);
    }

    static Stream<Consumer<DepartmentServiceImpl>> workspaceScopedCalls() {
        return Stream.of(
                svc -> svc.create(new CreateDepartmentRequest("IT Support")),
                svc -> svc.get(ID),
                svc -> svc.update(ID, new UpdateDepartmentRequest("IT", OPS_ID)));
    }

    @ParameterizedTest
    @MethodSource("workspaceScopedCalls")
    void failsBeforeAnyCallWithoutWorkspace_AC_001_15_AC_003_21_AC_012_14(Consumer<DepartmentServiceImpl> call) {
        var failure = new IllegalStateException("no Workspace is bound");
        when(scope.currentWorkspaceId()).thenThrow(failure);

        assertThatThrownBy(() -> call.accept(service)).isSameAs(failure);
        verifyNoInteractions(repository, audit, tracker, transactions);
    }

    @Test
    void stripsNameRenamesDepartmentSpaceAndRecordsAudit_AC_003_3_AC_003_5() {
        UUID spaceId = UUID.randomUUID();
        stored(current("IT"));
        when(repository.renameSpace(42L, "IT Support")).thenReturn(spaceId);

        var result = service.update(ID, request("  IT Support  "));

        verify(repository).renameDepartment(42L, "IT Support");
        verify(repository).renameSpace(42L, "IT Support");
        verify(repository, never()).setDefaultProject(anyLong(), any());
        assertThat(result.departmentId()).isEqualTo(ID);
        assertThat(result.name()).isEqualTo("IT Support");
        verify(audit)
                .record(
                        AuditAction.DEPARTMENT_CHANGE,
                        "DEPARTMENT",
                        ID,
                        Map.of(
                                "operation",
                                "UPDATE",
                                "before",
                                Map.of("name", "IT"),
                                "after",
                                Map.of("name", "IT Support"),
                                "spaceId",
                                spaceId));
        verifyNoMoreInteractions(audit);
    }

    @Test
    void writesNothingWhenNameAndEmptyDefaultAreUnchanged_AC_003_14_AC_012_10() {
        stored(current("IT"));

        var result = service.update(ID, request("  IT "));

        assertThat(result.departmentId()).isEqualTo(ID);
        assertThat(result.name()).isEqualTo("IT");
        assertThat(result.defaultProject()).isNull();
        verify(repository, never()).renameDepartment(anyLong(), anyString());
        verify(repository, never()).renameSpace(anyLong(), anyString());
        verify(repository, never()).setDefaultProject(anyLong(), any());
        verifyNoInteractions(audit, tracker);
    }

    static Stream<Arguments> unchangedOrConcurrentDefaults() {
        return Stream.of(Arguments.of(withDefault(OPS), OPS), Arguments.of(withDefault(SUP), SUP));
    }

    @ParameterizedTest
    @MethodSource("unchangedOrConcurrentDefaults")
    void keepsDefaultWithoutJiraWhenUnchangedOrConcurrentlyChanged_AC_012_10_AC_012_7_BUG_315(
            Current locked, ProjectOption lockedProject) {
        when(repository.findActive(ID)).thenReturn(Optional.of(withDefault(OPS)));
        when(repository.lockActive(ID)).thenReturn(Optional.of(locked));
        when(repository.lockActiveProject(42L, lockedProject.projectId())).thenReturn(Optional.of(lockedProject));

        var result = service.update(ID, new UpdateDepartmentRequest("IT", OPS_ID));

        assertThat(result.defaultProject())
                .isEqualTo(
                        new DepartmentProjectOptionResponse(lockedProject.projectId(), lockedProject.jiraProjectKey()));
        verify(repository, never()).findActiveProject(anyLong(), any());
        verify(repository, never()).setDefaultProject(anyLong(), any());
        verifyNoInteractions(tracker, audit);
    }

    static Stream<Arguments> departmentReads() {
        var ops = new DepartmentProjectOptionResponse(OPS_ID, "OPS");
        var sup = new DepartmentProjectOptionResponse(SUP_ID, "SUP");
        return Stream.of(
                Arguments.of(withDefault(OPS), List.of(OPS, SUP), ops, List.of(ops, sup)),
                Arguments.of(current("IT"), List.of(), null, List.of()));
    }

    @ParameterizedTest
    @MethodSource("departmentReads")
    void readsActiveDepartmentAndProjects_AC_003_1_AC_012_1_AC_012_3(
            Current row,
            List<ProjectOption> storedProjects,
            DepartmentProjectOptionResponse expectedDefault,
            List<DepartmentProjectOptionResponse> expectedProjects) {
        when(repository.findActive(ID)).thenReturn(Optional.of(row));
        when(repository.activeProjects(42L)).thenReturn(storedProjects);

        var result = service.get(ID);

        assertThat(result.departmentId()).isEqualTo(ID);
        assertThat(result.name()).isEqualTo("IT");
        assertThat(result.defaultProject()).isEqualTo(expectedDefault);
        assertThat(result.projects()).containsExactlyElementsOf(expectedProjects);
    }

    static Stream<Consumer<DepartmentServiceImpl>> departmentLookups() {
        return Stream.of(svc -> svc.get(ID), svc -> svc.update(ID, new UpdateDepartmentRequest("IT", OPS_ID)));
    }

    @ParameterizedTest
    @MethodSource("departmentLookups")
    void throwsNotFoundWhenNoActiveDepartment_AC_003_2(Consumer<DepartmentServiceImpl> call) {
        when(repository.findActive(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> call.accept(service))
                .isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG04"));
        verify(repository, never()).renameDepartment(anyLong(), anyString());
        verifyNoInteractions(audit, tracker);
    }

    @Test
    void recordsNoAuditWhenSpaceRenameFails_AC_003_17() {
        stored(current("IT"));
        var failure = new IllegalStateException("no Space");
        when(repository.renameSpace(42L, "HR")).thenThrow(failure);

        assertThatThrownBy(() -> service.update(ID, request("HR"))).isSameAs(failure);
        verifyNoInteractions(audit);
    }

    @Test
    void refusesAProjectOutsideTheDepartmentBeforeJira_AC_012_5() {
        when(repository.findActive(ID)).thenReturn(Optional.of(current("IT")));
        when(repository.findActiveProject(42L, OPS_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(ID, new UpdateDepartmentRequest("HR", OPS_ID)))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(error.getCode()).isEqualTo("MSG04");
                    assertThat(error.getParams()).isEmpty();
                    assertThat(error.getField()).isEqualTo("defaultProjectId");
                });
        verify(repository, never()).lockActive(any());
        verify(repository, never()).renameDepartment(anyLong(), anyString());
        verify(transactions, never()).getTransaction(writeTransaction());
        verifyNoInteractions(tracker, audit);
    }

    @ParameterizedTest
    @CsvSource({
        "NOT_READY, MSG157, project_name, OPS",
        "DENIED, MSG156, tracker_name, Jira",
        "UNAVAILABLE, MSG156, tracker_name, Jira"
    })
    void mapsEachFailedCheckToItsFieldError_AC_012_8_AC_012_9(
            ChatbotProjectCheck outcome, String code, String param, String value) {
        when(repository.findActive(ID)).thenReturn(Optional.of(current("IT")));
        when(repository.findActiveProject(42L, OPS_ID)).thenReturn(Optional.of(OPS));
        when(tracker.checkChatbotProject("OPS")).thenReturn(outcome);

        assertThatThrownBy(() -> service.update(ID, new UpdateDepartmentRequest("HR", OPS_ID)))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(error.getCode()).isEqualTo(code);
                    assertThat(error.getParams()).isEqualTo(Map.of(param, value));
                    assertThat(error.getField()).isEqualTo("defaultProjectId");
                });
        verify(repository, never()).lockActive(any());
        verify(repository, never()).renameDepartment(anyLong(), anyString());
        verify(repository, never()).setDefaultProject(anyLong(), any());
        verify(transactions, never()).getTransaction(writeTransaction());
        verifyNoInteractions(audit);
    }

    @Test
    void refusesAProjectGoneWhenTheWriteStarts_AC_012_13() {
        stored(current("IT"));
        when(repository.findActiveProject(42L, OPS_ID)).thenReturn(Optional.of(OPS));
        when(tracker.checkChatbotProject("OPS")).thenReturn(ChatbotProjectCheck.READY);
        when(repository.lockActiveProject(42L, OPS_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(ID, new UpdateDepartmentRequest("HR", OPS_ID)))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG04");
                    assertThat(error.getField()).isEqualTo("defaultProjectId");
                });
        verify(repository, never()).renameDepartment(anyLong(), anyString());
        verify(repository, never()).setDefaultProject(anyLong(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void checksJiraStoresDefaultProjectAndAudits_AC_012_2_AC_012_4_AC_012_7_AC_012_11_AC_012_12() {
        stored(current("IT"));
        when(repository.findActiveProject(42L, OPS_ID)).thenReturn(Optional.of(OPS));
        when(tracker.checkChatbotProject("OPS")).thenReturn(ChatbotProjectCheck.READY);
        when(repository.lockActiveProject(42L, OPS_ID)).thenReturn(Optional.of(OPS));
        when(repository.activeProjects(42L)).thenReturn(List.of(OPS, SUP));

        var result = service.update(ID, new UpdateDepartmentRequest("IT", OPS_ID));

        InOrder order = inOrder(repository, tracker, transactions);
        order.verify(repository).findActiveProject(42L, OPS_ID);
        order.verify(tracker).checkChatbotProject("OPS");
        order.verify(transactions).getTransaction(writeTransaction());
        order.verify(repository).lockActive(ID);
        verify(repository).setDefaultProject(42L, 7L);
        verify(repository, never()).renameDepartment(anyLong(), anyString());
        verify(repository, never()).renameSpace(anyLong(), anyString());
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("name", "IT");
        before.put("defaultProject", null);
        verify(audit)
                .record(
                        AuditAction.DEPARTMENT_CHANGE,
                        "DEPARTMENT",
                        ID,
                        Map.of(
                                "operation",
                                "UPDATE",
                                "before",
                                before,
                                "after",
                                Map.of(
                                        "name",
                                        "IT",
                                        "defaultProject",
                                        Map.of("projectId", OPS_ID, "jiraProjectKey", "OPS"))));
        assertThat(result.name()).isEqualTo("IT");
        assertThat(result.defaultProject()).isEqualTo(new DepartmentProjectOptionResponse(OPS_ID, "OPS"));
        assertThat(result.projects()).hasSize(2);
    }

    @Test
    void auditsNameSpaceAndClearedDefault_AC_012_6_AC_012_11() {
        UUID spaceId = UUID.randomUUID();
        stored(withDefault(SUP));
        when(repository.renameSpace(42L, "HR")).thenReturn(spaceId);

        var result = service.update(ID, request("HR"));

        verify(repository).setDefaultProject(42L, null);
        assertThat(result.defaultProject()).isNull();
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", "HR");
        after.put("defaultProject", null);
        verify(audit)
                .record(
                        AuditAction.DEPARTMENT_CHANGE,
                        "DEPARTMENT",
                        ID,
                        Map.of(
                                "operation",
                                "UPDATE",
                                "before",
                                Map.of(
                                        "name",
                                        "IT",
                                        "defaultProject",
                                        Map.of("projectId", SUP_ID, "jiraProjectKey", "SUP")),
                                "after",
                                after,
                                "spaceId",
                                spaceId));
        verifyNoInteractions(tracker);
    }

    @Test
    void deletesDepartmentRemovesProjectsHidesSpaceAndAudits_AC_019_2_AC_019_6() {
        UUID spaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(repository.lockActive(ID)).thenReturn(Optional.of(current("IT")));
        when(repository.removeActiveProjects(42L)).thenReturn(List.of(projectId));
        when(repository.setSpaceStatus(42L, "HIDDEN")).thenReturn(spaceId);

        service.delete(ID);

        verify(repository).markDeleted(42L);
        verify(audit)
                .record(
                        AuditAction.DEPARTMENT_CHANGE,
                        "DEPARTMENT",
                        ID,
                        Map.of(
                                "operation",
                                "DELETE",
                                "name",
                                "IT",
                                "spaceId",
                                spaceId,
                                "removedProjectIds",
                                List.of(projectId)));
    }

    @Test
    void throwsNotFoundWhenDeletingNoActiveDepartment_AC_019_10() {
        when(repository.lockActive(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(ID))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "MSG04");
        verify(repository, never()).markDeleted(anyLong());
        verifyNoInteractions(audit);
    }

    @Test
    void recordsNoAuditWhenSpaceIsMissingOnDelete_AC_019_12() {
        when(repository.lockActive(ID)).thenReturn(Optional.of(current("IT")));
        var failure = new IllegalStateException("no Space");
        when(repository.setSpaceStatus(42L, "HIDDEN")).thenThrow(failure);

        assertThatThrownBy(() -> service.delete(ID)).isSameAs(failure);
        verifyNoInteractions(audit);
    }

    @Test
    void deleteFailsBeforeAnyRepositoryCallWithoutWorkspace_AC_019_15() {
        var failure = new IllegalStateException("no Workspace is bound");
        when(scope.currentWorkspaceId()).thenThrow(failure);

        assertThatThrownBy(() -> service.delete(ID)).isSameAs(failure);
        verifyNoInteractions(repository, audit);
    }

    @Test
    void readsProjectCount_AC_019_1() {
        when(repository.findActive(ID)).thenReturn(Optional.of(current("IT")));
        when(repository.countProjects(42L)).thenReturn(3);

        assertThat(service.get(ID).projectCount()).isEqualTo(3);
    }

    @Test
    void restoresDepartmentAndSpaceAndAudits_AC_021_1_AC_021_2_AC_021_4() {
        UUID spaceId = UUID.randomUUID();
        when(repository.lockDeleted(ID)).thenReturn(Optional.of(new DepartmentRepository.Deleted(42L, "IT")));
        when(repository.setSpaceStatus(42L, "ACTIVE")).thenReturn(spaceId);

        var result = service.restore(ID);

        assertThat(result.departmentId()).isEqualTo(ID);
        assertThat(result.name()).isEqualTo("IT");
        verify(repository).markActive(42L);
        verify(repository, never()).removeActiveProjects(anyLong());
        verify(audit)
                .record(
                        AuditAction.DEPARTMENT_CHANGE,
                        "DEPARTMENT",
                        ID,
                        Map.of("operation", "RESTORE", "name", "IT", "spaceId", spaceId));
    }

    @Test
    void throwsNotFoundWhenRestoringNoDeletedDepartment_AC_021_6() {
        when(repository.lockDeleted(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.restore(ID))
                .isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG04"));
        verify(repository, never()).markActive(anyLong());
        verifyNoInteractions(audit);
    }

    @Test
    void recordsNoAuditWhenSpaceIsMissingOnRestore_AC_021_8() {
        when(repository.lockDeleted(ID)).thenReturn(Optional.of(new DepartmentRepository.Deleted(42L, "IT")));
        var failure = new IllegalStateException("no Space");
        when(repository.setSpaceStatus(42L, "ACTIVE")).thenThrow(failure);

        assertThatThrownBy(() -> service.restore(ID)).isSameAs(failure);
        verifyNoInteractions(audit);
    }

    @Test
    void restoreFailsBeforeAnyRepositoryCallWithoutWorkspace_AC_021_11() {
        var failure = new IllegalStateException("no Workspace is bound");
        when(scope.currentWorkspaceId()).thenThrow(failure);

        assertThatThrownBy(() -> service.restore(ID)).isSameAs(failure);
        verifyNoInteractions(repository, audit);
    }
}
