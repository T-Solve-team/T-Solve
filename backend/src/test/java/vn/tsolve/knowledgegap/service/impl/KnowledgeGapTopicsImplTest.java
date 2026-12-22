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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    @ParameterizedTest(name = "department filter present: {0}")
    @ValueSource(booleans = {true, false})
    void
            countsOpenTopicsOfGivenDepartmentsOrOfTheWholeWorkspaceWhenNoneAndPerformsNoAccessCheck_Edge33_AC_009_1_AC_009_2_AC_009_4(
                    boolean filtered) {
        Set<UUID> departmentIds = filtered ? Set.of(DEPT_A, DEPT_B) : Set.of();
        when(tenantContext.requireWorkspaceId()).thenReturn(WORKSPACE_ID);
        when(topics.countByStatusAndDepartmentIdIn(GapStatus.OPEN, departmentIds))
                .thenReturn(5L);
        when(topics.countByStatus(GapStatus.OPEN)).thenReturn(9L);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        long count = service.openCount(departmentIds);

        assertThat(count).isEqualTo(filtered ? 5L : 9L);
        verify(tenantContext).requireWorkspaceId();
        if (filtered) {
            verify(topics).countByStatusAndDepartmentIdIn(GapStatus.OPEN, departmentIds);
            verify(topics, never()).countByStatus(any());
        } else {
            verify(topics).countByStatus(GapStatus.OPEN);
            verify(topics, never()).countByStatusAndDepartmentIdIn(any(), any());
        }
        verifyNoMoreInteractions(topics);
    }

    @Test
    void countsNothingForNullDepartmentIdsOrWithoutABoundWorkspace_Edge33_AC_009_3() {
        assertThatThrownBy(() -> service.openCount(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.openCount(Collections.singleton(null)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(topics, tenantContext);

        when(tenantContext.requireWorkspaceId())
                .thenThrow(new NoTenantException("no Workspace is bound to this thread"));

        assertThatThrownBy(() -> service.openCount(Set.of())).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> service.openCount(Set.of(DEPT_A))).isInstanceOf(NoTenantException.class);

        verifyNoInteractions(topics);
    }

    @Test
    void declaresReadOnlyTransactionAndNoAuthorizationAnnotation_AC_009_4() throws Exception {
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
    }
}
