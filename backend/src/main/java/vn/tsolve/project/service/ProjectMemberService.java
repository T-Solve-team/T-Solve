package vn.tsolve.project.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectSummaryResponse;

/** Project Detail and My Projects reads (STORY-001, STORY-017). */
public interface ProjectMemberService {

    /** Projects of which the signed-in Project Manager is a Project Manager, ordered by key (STORY-017). */
    List<MyProjectRow> listMyProjects();

    ProjectSummaryResponse getProject(UUID projectId);

    List<ProjectMemberResponse> listMembers(UUID projectId);
}
