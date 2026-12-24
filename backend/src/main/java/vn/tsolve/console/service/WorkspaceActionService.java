package vn.tsolve.console.service;

import java.util.UUID;
import vn.tsolve.console.dto.InvitationResent;
import vn.tsolve.console.dto.WorkspaceActionRequest;
import vn.tsolve.console.dto.WorkspaceActionResult;
import vn.tsolve.platform.dto.WorkspaceStatus;

public interface WorkspaceActionService {
    WorkspaceActionResult changeStatus(UUID id, WorkspaceStatus target, WorkspaceActionRequest request, String actor);

    InvitationResent resendFirstAdminInvitation(UUID id, String actor);
}
