package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.KnowledgeGapTopics;

class KnowledgeGapTopicsImplTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("15000000-0000-0000-0000-000000000001");
    private static final UUID DEPT_A = UUID.fromString("15000000-0000-0000-0001-000000000001");
    private static final UUID DEPT_B = UUID.fromString("15000000-0000-0000-0001-000000000002");

    private KnowledgeGapTopicRepository topics;
    private TenantContext tenantContext;
    private KnowledgeGapTopics service;

    @BeforeEach
    void setUp() {
        topics = mock(KnowledgeGapTopicRepository.class);
        tenantContext = mock(TenantContext.class);
        service = new KnowledgeGapTopicsImpl(topics, tenantContext);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void countsOpenTopicsForGivenDepartments_AC_009_1() {
        Set<UUID> departmentIds = Set.of(DEPT_A, DEPT_B);
        when(tenantContext.requireWorkspaceId()).thenReturn(WORKSPACE_ID);
        when(topics.countByStatusAndDepartmentIdIn(GapStatus.OPEN, departmentIds))
                .thenReturn(5L);

        long count = service.openCount(departmentIds);

        assertThat(count).isEqualTo(5L);
        verify(tenantContext).requireWorkspaceId();
        verify(topics).countByStatusAndDepartmentIdIn(GapStatus.OPEN, departmentIds);
        verify(topics, never()).countByStatus(any());
        verifyNoMoreInteractions(topics);
    }

    @Test
    void countsAllOpenTopicsInWorkspaceWhenDepartmentSetIsEmpty_Edge33_AC_009_2() {
        when(tenantContext.requireWorkspaceId()).thenReturn(WORKSPACE_ID);
        when(topics.countByStatus(GapStatus.OPEN)).thenReturn(9L);

        long count = service.openCount(Set.of());

        assertThat(count).isEqualTo(9L);
        verify(tenantContext).requireWorkspaceId();
        verify(topics).countByStatus(GapStatus.OPEN);
        verify(topics, never()).countByStatusAndDepartmentIdIn(any(), any());
        verifyNoMoreInteractions(topics);
    }

    @Test
    void rejectsNullDepartmentIdsAndCountsNothing_Edge33_AC_009_3() {
        assertThatThrownBy(() -> service.openCount(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.openCount(Collections.singleton(null)))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(topics, tenantContext);
    }

    @Test
    void propagatesTenantExceptionWhenNoWorkspaceIsBoundAndCountsNothing_Edge33_AC_009_3() {
        when(tenantContext.requireWorkspaceId())
                .thenThrow(new NoTenantException("no Workspace is bound to this thread"));

        assertThatThrownBy(() -> service.openCount(Set.of())).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> service.openCount(Set.of(DEPT_A))).isInstanceOf(NoTenantException.class);

        verifyNoInteractions(topics);
    }

    @Test
    void declaresReadOnlyTransactionAndPerformsNoAccessCheck_AC_009_4() throws Exception {
        Transactional transactional = KnowledgeGapTopicsImpl.class.getAnnotation(Transactional.class);
        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isTrue();

        Method interfaceMethod = KnowledgeGapTopics.class.getMethod("openCount", Set.class);
        Method implMethod = KnowledgeGapTopicsImpl.class.getMethod("openCount", Set.class);
        assertThat(KnowledgeGapTopics.class.getAnnotation(PreAuthorize.class)).isNull();
        assertThat(KnowledgeGapTopicsImpl.class.getAnnotation(PreAuthorize.class))
                .isNull();
        assertThat(interfaceMethod.getAnnotation(PreAuthorize.class)).isNull();
        assertThat(implMethod.getAnnotation(PreAuthorize.class)).isNull();

        Constructor<?>[] constructors = KnowledgeGapTopicsImpl.class.getDeclaredConstructors();
        assertThat(constructors).hasSize(1);
        assertThat(constructors[0].getParameterTypes())
                .containsExactly(KnowledgeGapTopicRepository.class, TenantContext.class);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        when(tenantContext.requireWorkspaceId()).thenReturn(WORKSPACE_ID);
        when(topics.countByStatus(GapStatus.OPEN)).thenReturn(3L);
        when(topics.countByStatusAndDepartmentIdIn(GapStatus.OPEN, Set.of(DEPT_A)))
                .thenReturn(2L);

        assertThat(service.openCount(Set.of())).isEqualTo(3L);
        assertThat(service.openCount(Set.of(DEPT_A))).isEqualTo(2L);
        verify(topics).countByStatus(GapStatus.OPEN);
        verify(topics).countByStatusAndDepartmentIdIn(GapStatus.OPEN, Set.of(DEPT_A));
        verifyNoMoreInteractions(topics);
    }
}
