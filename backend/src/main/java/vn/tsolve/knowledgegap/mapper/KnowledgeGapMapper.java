package vn.tsolve.knowledgegap.mapper;

import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapExampleResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapLinkResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;

@Mapper
public interface KnowledgeGapMapper {

    @Mapping(target = "id", source = "topic.id")
    @Mapping(target = "title", source = "topic.title")
    @Mapping(target = "department", source = "department")
    @Mapping(target = "status", source = "topic.status")
    @Mapping(target = "reopened", source = "topic.reopened")
    @Mapping(target = "signalCount", source = "topic.signalCount")
    @Mapping(target = "signalCountLast30Days", source = "signalCountLast30Days")
    @Mapping(target = "lastSignalAt", source = "topic.lastSignalAt")
    @Mapping(target = "assignee", source = "assignee")
    @Mapping(target = "dueDate", source = "topic.dueDate")
    @Mapping(target = "overdue", source = "overdue")
    KnowledgeGapResponse toResponse(
            KnowledgeGapTopic topic,
            GapDepartmentResponse department,
            GapPersonResponse assignee,
            int signalCountLast30Days,
            boolean overdue);

    @Mapping(target = "id", source = "topic.id")
    @Mapping(target = "title", source = "topic.title")
    @Mapping(target = "department", source = "department")
    @Mapping(target = "status", source = "topic.status")
    @Mapping(target = "reopened", source = "topic.reopened")
    @Mapping(target = "signalCount", source = "topic.signalCount")
    @Mapping(target = "signalCountLast30Days", source = "signalCountLast30Days")
    @Mapping(target = "lastSignalAt", source = "topic.lastSignalAt")
    @Mapping(target = "assignee", source = "assignee")
    @Mapping(target = "dueDate", source = "topic.dueDate")
    @Mapping(target = "overdue", source = "overdue")
    @Mapping(target = "createdAt", source = "topic.createdAt")
    @Mapping(target = "examples", source = "examples")
    @Mapping(target = "closedAt", source = "topic.closedAt")
    @Mapping(target = "closedBy", source = "closedBy")
    @Mapping(target = "link", source = "link")
    @Mapping(target = "reopenedAt", source = "topic.reopenedAt")
    @Mapping(target = "previousLink", source = "previousLink")
    KnowledgeGapDetailResponse toDetailResponse(
            KnowledgeGapTopic topic,
            GapDepartmentResponse department,
            GapPersonResponse assignee,
            int signalCountLast30Days,
            boolean overdue,
            List<KnowledgeGapExampleResponse> examples,
            String closedBy,
            KnowledgeGapLinkResponse link,
            KnowledgeGapLinkResponse previousLink);

    @Mapping(target = "text", source = "signal.text")
    @Mapping(target = "kind", source = "signal.kind")
    @Mapping(target = "occurredAt", source = "signal.occurredAt")
    @Mapping(target = "issueKey", source = "issueKey")
    KnowledgeGapExampleResponse toExampleResponse(KnowledgeGapSignal signal, String issueKey);
}
