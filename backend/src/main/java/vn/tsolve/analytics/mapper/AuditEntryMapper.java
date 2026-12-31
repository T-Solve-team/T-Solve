package vn.tsolve.analytics.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import vn.tsolve.analytics.dto.AuditEntryResponse;
import vn.tsolve.analytics.entity.AuditLogEntry;
import vn.tsolve.common.audit.AuditAction;

@Mapper
public interface AuditEntryMapper {
    @Mapping(target = "actor", source = "entry.actorEmail")
    @Mapping(target = "resourceType", source = "entry.targetType")
    @Mapping(target = "resourceId", source = "entry.targetId")
    @Mapping(target = "resourceName", source = "resourceName")
    @Mapping(target = "summary", expression = "java(summary(entry))")
    AuditEntryResponse toResponse(AuditLogEntry entry, String resourceName);

    default String summary(AuditLogEntry entry) {
        var details = entry.getDetails();
        if (entry.getAction() == AuditAction.ISSUE_STATUS_CHANGE && details != null) {
            return details.get("issueKey") + ": " + details.get("from") + " to " + details.get("to") + ".";
        }
        if (entry.getAction() != AuditAction.WORKSPACE_RESTORED
                || details == null
                || !(details.get("snapshotTime") instanceof String snapshotTime)
                || snapshotTime.isBlank()
                || !(details.get("consentRef") instanceof String consentRef)
                || consentRef.isBlank()) {
            return null;
        }
        return "Snapshot: " + snapshotTime + ". Consent reference: " + consentRef + ".";
    }
}
