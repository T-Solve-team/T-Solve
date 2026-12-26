package vn.tsolve.analytics.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import vn.tsolve.analytics.dto.AuditEntryResponse;
import vn.tsolve.analytics.entity.AuditLogEntry;
import vn.tsolve.common.audit.AuditAction;

@Mapper
public interface AuditEntryMapper {
    @Mapping(target = "actor", source = "actorEmail")
    @Mapping(target = "resourceType", source = "targetType")
    @Mapping(target = "resourceId", source = "targetId")
    @Mapping(target = "summary", expression = "java(summary(entry))")
    AuditEntryResponse toResponse(AuditLogEntry entry);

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
