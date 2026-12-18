package vn.tsolve.knowledgegap.service;

import java.util.List;
import org.springframework.data.domain.Page;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapListQuery;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;

public interface KnowledgeGapQueryService {

    Page<KnowledgeGapResponse> list(TSolveUser user, GapListQuery query);

    KnowledgeGapDetailResponse detail(TSolveUser user, String gapId);

    List<GapDepartmentResponse> departments(TSolveUser user);

    List<AssigneeOption> assignees(String q);
}
