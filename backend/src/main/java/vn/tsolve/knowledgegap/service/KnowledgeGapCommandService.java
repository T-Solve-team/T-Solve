package vn.tsolve.knowledgegap.service;

import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.RenameKnowledgeGapRequest;

public interface KnowledgeGapCommandService {

    KnowledgeGapDetailResponse assign(TSolveUser user, String gapId, AssignKnowledgeGapRequest request);

    KnowledgeGapDetailResponse rename(TSolveUser user, String gapId, RenameKnowledgeGapRequest request);

    KnowledgeGapDetailResponse close(TSolveUser user, String gapId, CloseKnowledgeGapRequest request);
}
