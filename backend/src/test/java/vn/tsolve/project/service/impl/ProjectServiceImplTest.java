package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.project.dto.ProjectResponse;
import vn.tsolve.project.entity.Project;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.repository.ProjectLinkRepository;
import vn.tsolve.project.repository.ProjectRepository;

@ExtendWith(MockitoExtension.class)
class ProjectServiceImplTest {
    private static final UUID PROJECT = new UUID(127, 10);
    private static final UUID DEPARTMENT = new UUID(127, 1);

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private ProjectLinkRepository links;

    @Test
    void findsTheActiveProjectOfAJiraKey() {
        Project project = mock(Project.class);
        given(project.getPublicId()).willReturn(PROJECT);
        given(projectRepository.findByJiraProjectKeyAndStatus("ITSUP", ProjectStatus.ACTIVE))
                .willReturn(Optional.of(project));
        assertThat(service().findActivePublicIdByJiraProjectKey("ITSUP")).contains(PROJECT);
    }

    @Test
    void findsNothingWhenNoActiveProjectHasTheKey() {
        given(projectRepository.findByJiraProjectKeyAndStatus("OTHER", ProjectStatus.ACTIVE))
                .willReturn(Optional.empty());
        assertThat(service().findActivePublicIdByJiraProjectKey("OTHER")).isEmpty();
    }

    @Test
    void findsTheDepartmentOfAProject() {
        given(links.readProject(PROJECT))
                .willReturn(
                        Optional.of(new ProjectResponse(PROJECT, DEPARTMENT, "ITSUP", List.of("10002"), 3, "ACTIVE")));
        assertThat(service().findDepartmentPublicId(PROJECT)).contains(DEPARTMENT);
    }

    private ProjectServiceImpl service() {
        return new ProjectServiceImpl(projectRepository, links);
    }
}
