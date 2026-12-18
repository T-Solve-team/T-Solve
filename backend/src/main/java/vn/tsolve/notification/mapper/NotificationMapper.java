package vn.tsolve.notification.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import vn.tsolve.notification.dto.NotificationLinks;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.entity.Notification;

@Mapper
public interface NotificationMapper {

    @Mapping(target = "targetType", source = "target.targetType")
    @Mapping(target = "targetId", source = "target.targetId")
    @Mapping(target = "targetTitle", source = "target.title")
    @Mapping(target = "link", source = "notification", qualifiedByName = "link")
    NotificationResponse toResponse(Notification notification);

    /**
     * In-app path of the target, per the spec table "Targets and links"; null for a keyless Issue (AC-003.2,
     * AC-005.11).
     */
    @Named("link")
    default String link(Notification notification) {
        return NotificationLinks.path(notification.getType(), notification.getTarget());
    }
}
