package vn.tsolve.knowledgegap.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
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
}
