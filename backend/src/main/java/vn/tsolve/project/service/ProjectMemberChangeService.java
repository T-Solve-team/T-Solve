package vn.tsolve.project.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.project.dto.AddProjectMembersRequest;
import vn.tsolve.project.dto.MemberCandidateResponse;
import vn.tsolve.project.dto.ProjectMemberResponse;

/**
 * The members of a Project chosen in T-Solve WHILE no Jira project role is mapped (STORY-023). An Admin changes both
 * roles, a Project Manager of the Project only its Resolvers (decision P17).
 */
public interface ProjectMemberChangeService {

    /** At most 20 Accounts that can be added with the role (AC-023.1, AC-023.2, AC-023.3). */
    List<MemberCandidateResponse> listCandidates(UUID projectId, ProjectMemberResponse.Role role, String q);

    /** Adds everyone or nobody and answers the new member list (AC-023.4 to AC-023.6). */
    List<ProjectMemberResponse> addMembers(UUID projectId, AddProjectMembersRequest request);

    /** Removes one member and answers the new member list (AC-023.7, AC-023.8). */
    List<ProjectMemberResponse> removeMember(UUID projectId, UUID userId);
}
