package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.repository.ProjectIssueTypeRepository;
import vn.tsolve.tracker.dto.IssueTypeRef;

@ExtendWith(MockitoExtension.class)
class ProjectIssueTypeSettingsTest {
    private static final UUID PROJECT = new UUID(730, 1);
    private static final IssueTypeRef TASK = new IssueTypeRef("10015", false, 0);
    private static final IssueTypeRef EPIC = new IssueTypeRef("10000", false, 1);

    @Mock
    private TenantScope tenantScope;

    @Mock
    private ProjectIssueTypeRepository repository;

    @ParameterizedTest
    @CsvSource(
            nullValues = "NONE",
            value = {
                "false, 0, true",
                "false, NONE, true",
                "false, 1, false",
                "false, 2, false",
                "true, -1, false",
                "true, 0, false"
            })
    void supportsEveryStandardTypeWhileNobodyHasChosen_AC_022_10(boolean subtask, Integer level, boolean supported) {
        given(repository.find(PROJECT)).willReturn(Optional.empty());

        assertThat(settings().supports(PROJECT, new IssueTypeRef("1", subtask, level)))
                .isEqualTo(supported);
    }

    @Test
    void supportsOnlyTheChosenTypesEvenAnEpic_AC_022_10() {
        given(repository.find(PROJECT)).willReturn(Optional.of(List.of("10000")));

        assertThat(settings().supports(PROJECT, EPIC)).isTrue();
        assertThat(settings().supports(PROJECT, TASK)).isFalse();
    }

    @Test
    void answersTheDefaultForNoProjectAndThrowsWithoutAWorkspaceOrDatabase_AC_022_5_AC_022_6() {
        assertThat(settings().supports(null, TASK)).isTrue();
        assertThat(settings().supports(null, EPIC)).isFalse();
        verifyNoInteractions(repository);

        given(repository.find(PROJECT)).willThrow(new DataAccessResourceFailureException("down"));
        assertThatThrownBy(() -> settings().supports(PROJECT, TASK))
                .isInstanceOf(DataAccessResourceFailureException.class);

        given(tenantScope.currentWorkspaceId()).willThrow(new NoTenantException("none"));
        assertThatThrownBy(() -> settings().supports(PROJECT, TASK)).isInstanceOf(NoTenantException.class);
    }

    private ProjectIssueTypeSettings settings() {
        return new ProjectIssueTypeSettings(tenantScope, repository);
    }
}
