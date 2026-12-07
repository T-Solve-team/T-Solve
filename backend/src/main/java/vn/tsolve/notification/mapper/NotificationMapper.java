package vn.tsolve.notification.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.entity.Notification;

@Mapper
public interface NotificationMapper {

    @Mapping(target = "targetType", source = "target.targetType")
    @Mapping(target = "targetId", source = "target.targetId")
    @Mapping(target = "targetTitle", source = "target.title")
    @Mapping(target = "link", source = "notification", qualifiedByName = "link")
    NotificationResponse toResponse(Notification notification);

    /** In-app path of the target, per the spec table "Targets and links". */
    @Named("link")
    default String link(Notification notification) {
        var target = notification.getTarget();
        return switch (target.targetType()) {
            case ISSUE -> "/issue-assist/" + target.targetId();
            case SOLUTION -> "/tickets/" + target.targetId();
            case KNOWLEDGE_GAP -> "/knowledge-gaps/" + target.targetId();
            case PROJECT ->
                switch (notification.getType()) {
                    case PROJECT_HANDED_OVER -> "/review-queue";
                    default -> "/jira-integration/projects/" + target.targetId();
                };
        };
    }
}
