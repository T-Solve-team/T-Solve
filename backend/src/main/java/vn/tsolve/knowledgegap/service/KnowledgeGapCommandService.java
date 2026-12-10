package vn.tsolve.knowledgegap.service;

import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;

public interface KnowledgeGapCommandService {

    KnowledgeGapDetailResponse assign(TSolveUser user, String gapId, AssignKnowledgeGapRequest request);

    KnowledgeGapDetailResponse close(TSolveUser user, String gapId, CloseKnowledgeGapRequest request);
}
