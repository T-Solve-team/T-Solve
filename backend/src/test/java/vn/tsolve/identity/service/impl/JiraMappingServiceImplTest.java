package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse.Option;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.CategoryMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;
import vn.tsolve.identity.dto.ReplaceJiraMappingRequest;
import vn.tsolve.identity.repository.JiraMappingRepository;
import vn.tsolve.identity.service.JiraDirectoryReader;
import vn.tsolve.identity.signin.port.TenantScope;

class JiraMappingServiceImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID DEPT_A = UUID.randomUUID();
    private static final UUID DEPT_B = UUID.randomUUID();

    private TenantScope scope;
    private JiraMappingRepository repository;
    private AuditService audit;
    private JiraDirectoryReader directory;
    private JiraMappingServiceImpl service;

    @BeforeEach
    void setUp() {
        scope = mock(TenantScope.class);
        repository = mock(JiraMappingRepository.class);
        audit = mock(AuditService.class);
        directory = mock(JiraDirectoryReader.class);
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        service = new JiraMappingServiceImpl(scope, repository, audit, directory);
    }

    private static JiraMappingResponse baseline() {
        return new JiraMappingResponse(
                List.of(new ProjectRoleMapping("r1", "Managers", ProjectRole.PROJECT_MANAGER)),
                List.of(new GroupMapping("g1", "Support", new DepartmentRefResponse(DEPT_A, "Support"))),
                List.of(new CategoryMapping("c1", "Ops", new DepartmentRefResponse(DEPT_B, "Ops"))));
    }

    @Test
    void readsStoredEffectiveMappingAndDirectoryOptions() {
        var stored = baseline();
        var effective = new JiraMappingResponse(List.of(), List.of(), List.of());
        when(repository.read(false)).thenReturn(stored);
        when(repository.read(true)).thenReturn(effective);
        var roles = List.of(new Option("r1", "Managers"));
        var groups = List.of(new Option("g1", "Support"));
        var categories = List.of(new Option("c1", "Ops"));
        var departments = List.of(new DepartmentRefResponse(DEPT_A, "Support"));
        when(directory.readOptions()).thenReturn(new JiraDirectoryReader.Options(roles, groups, categories));
        when(repository.findActiveDepartments()).thenReturn(departments);

        assertThat(service.getMapping()).isSameAs(stored);
        assertThat(service.getEffectiveMapping()).isSameAs(effective);
        assertThat(service.getOptions())
                .isEqualTo(new JiraMappingOptionsResponse(roles, groups, categories, departments));
    }

    @Test
    void rejectsReplacementWhenAnyReferencedDepartmentIsMissingOrInactive() {
        when(repository.lockActiveDepartments(Set.of(DEPT_A, DEPT_B)))
                .thenReturn(Map.of(DEPT_A, new DepartmentRefResponse(DEPT_A, "Support")));

        assertThatThrownBy(() -> service.replaceMapping(new ReplaceJiraMappingRequest(baseline())))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG01"));
        verify(repository, never()).replace(any());
        verifyNoInteractions(audit);
    }

    @Test
    void skipsReplaceAndAuditWhenResolvedMappingMatchesCurrent() {
        var before = baseline();
        var input = new JiraMappingResponse(
                before.projectRoles(),
                List.of(new GroupMapping("g1", "Support", new DepartmentRefResponse(DEPT_A, "Stale Name"))),
                List.of(new CategoryMapping("c1", "Ops", new DepartmentRefResponse(DEPT_B, "Stale Ops"))));
        when(repository.lockActiveDepartments(Set.of(DEPT_A, DEPT_B)))
                .thenReturn(Map.of(
                        DEPT_A, new DepartmentRefResponse(DEPT_A, "Support"),
                        DEPT_B, new DepartmentRefResponse(DEPT_B, "Ops")));
        when(repository.read(false)).thenReturn(before);

        assertThat(service.replaceMapping(new ReplaceJiraMappingRequest(input))).isSameAs(before);
        verify(repository).lockReplacement();
        verify(repository, never()).replace(any());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"roles", "groups", "categories"})
    void replacesAndAuditsWhenAnySectionChanges(String section) {
        var before = baseline();
        var updated =
                switch (section) {
                    case "roles" ->
                        new JiraMappingResponse(
                                List.of(new ProjectRoleMapping("r2", "Resolvers", ProjectRole.RESOLVER)),
                                before.groups(),
                                before.categories());
                    case "groups" ->
                        new JiraMappingResponse(
                                before.projectRoles(),
                                List.of(new GroupMapping("g2", "IT", new DepartmentRefResponse(DEPT_A, "Support"))),
                                before.categories());
                    case "categories" ->
                        new JiraMappingResponse(
                                before.projectRoles(),
                                before.groups(),
                                List.of(new CategoryMapping(
                                        "c2", "Platform", new DepartmentRefResponse(DEPT_B, "Ops"))));
                    default -> throw new AssertionError(section);
                };
        when(repository.lockActiveDepartments(Set.of(DEPT_A, DEPT_B)))
                .thenReturn(Map.of(
                        DEPT_A, new DepartmentRefResponse(DEPT_A, "Support"),
                        DEPT_B, new DepartmentRefResponse(DEPT_B, "Ops")));
        when(repository.read(false)).thenReturn(before, updated);

        assertThat(service.replaceMapping(new ReplaceJiraMappingRequest(updated)))
                .isEqualTo(updated);
        verify(repository).replace(updated);
        verify(audit)
                .record(AuditAction.ROLE_CHANGE, "JIRA_MAPPING", WORKSPACE, Map.of("before", before, "after", updated));
    }
}
