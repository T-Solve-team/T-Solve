package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.console.dto.AuditEntryResponse;
import vn.tsolve.console.dto.OperatorAuditRecord;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.entity.OperatorAuditEntry;
import vn.tsolve.console.mapper.OperatorAuditMapper;
import vn.tsolve.console.repository.OperatorAuditEntryRepository;
import vn.tsolve.console.repository.OperatorAuditQuery;
import vn.tsolve.console.service.OperatorAuditService;

/**
 * Not {@code @Transactional}: the default transaction manager is the JPA one of the Workspace databases. A write joins
 * the caller's transaction on the catalog transaction manager; a read is one statement pair needing none.
 */
public class OperatorAuditServiceImpl implements OperatorAuditService {

    /** Existing SRS codes, as the Workspace audit log uses them: a bad date range, other bad parameters. */
    static final String MSG_BAD_RANGE = "MSG39";

    static final String MSG_BAD_PARAMETER = "MSG06";

    private final OperatorAuditEntryRepository repository;
    private final OperatorAuditMapper mapper;
    private final Clock clock;

    public OperatorAuditServiceImpl(OperatorAuditEntryRepository repository, OperatorAuditMapper mapper, Clock clock) {
        this.repository = repository;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Override
    public void record(OperatorAuditRecord entry) {
        requireText(entry.operatorEmail(), "operatorEmail");
        requireText(entry.action(), "action");
        requireText(entry.result(), "result");
        repository.append(new OperatorAuditEntry(
                null,
                clock.instant(),
                entry.operatorEmail(),
                entry.action(),
                entry.targetType(),
                entry.targetId(),
                entry.companyName(),
                entry.siteName(),
                entry.signupEmailMasked(),
                entry.reasonCode(),
                entry.note(),
                entry.shareReason(),
                entry.result(),
                entry.detail()));
    }

    @Override
    public Page<AuditEntryResponse> list(
            String action,
            String actor,
            UUID workspaceId,
            UUID signupId,
            Instant from,
            Instant to,
            int page,
            int size) {
        if (size < 1 || size > PAGE_SIZE) {
            throw badField(MSG_BAD_PARAMETER, "size");
        }
        if (page < 0) {
            throw badField(MSG_BAD_PARAMETER, "page");
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw badField(MSG_BAD_RANGE, "to");
        }
        if (workspaceId != null && signupId != null) {
            throw badField(MSG_BAD_PARAMETER, "signupId");
        }
        AuditTargetType targetType =
                workspaceId != null ? AuditTargetType.WORKSPACE : signupId != null ? AuditTargetType.SIGNUP : null;
        var query = new OperatorAuditQuery(
                blankToNull(action),
                blankToNull(actor),
                targetType,
                workspaceId != null ? workspaceId : signupId,
                from,
                to);
        var pageable = PageRequest.of(page, size);
        long total = repository.count(query);
        List<AuditEntryResponse> content = total <= pageable.getOffset()
                ? List.of()
                : repository.find(query, pageable.getOffset(), size).stream()
                        .map(mapper::toResponse)
                        .toList();
        return new PageImpl<>(content, pageable, total);
    }

    private static FieldMessageCodeException badField(String code, String field) {
        return new FieldMessageCodeException(HttpStatus.BAD_REQUEST, code, Map.of(), field);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("An Operator Audit entry needs " + name);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
