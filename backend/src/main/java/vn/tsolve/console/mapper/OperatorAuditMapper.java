package vn.tsolve.console.mapper;

import org.mapstruct.Mapper;
import vn.tsolve.console.dto.AuditEntryResponse;
import vn.tsolve.console.entity.OperatorAuditEntry;

@Mapper
public interface OperatorAuditMapper {
    AuditEntryResponse toResponse(OperatorAuditEntry entry);
}
