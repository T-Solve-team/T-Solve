package vn.tsolve.analytics.service.impl;

import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.analytics.dto.AuditEntryResponse;
import vn.tsolve.analytics.entity.AuditLogEntry;
import vn.tsolve.analytics.exception.InvalidAuditFilterException;
import vn.tsolve.analytics.mapper.AuditEntryMapper;
import vn.tsolve.analytics.repository.AuditLogEntryRepository;
import vn.tsolve.analytics.repository.AuditTargetNameRepository;
import vn.tsolve.analytics.service.AuditLogService;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.util.DistantPages;

@Service
@Transactional(readOnly = true)
public class AuditLogServiceImpl implements AuditLogService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private final AuditLogEntryRepository repository;
    private final AuditTargetNameRepository targets;
    private final AuditEntryMapper mapper;
    private final Clock clock;

    public AuditLogServiceImpl(
            AuditLogEntryRepository repository,
            AuditTargetNameRepository targets,
            AuditEntryMapper mapper,
            ObjectProvider<Clock> clocks) {
        this.repository = repository;
        this.targets = targets;
        this.mapper = mapper;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
    }

    @Override
    public Page<AuditEntryResponse> findEntries(
            String actor, String action, String from, String to, int page, int size, List<String> sort) {
        if (page < 0 || size < 1 || size > 100) {
            throw new InvalidAuditFilterException("MSG06");
        }
        Sort.Direction direction = Sort.Direction.DESC;
        if (sort != null && !sort.isEmpty()) {
            if (sort.size() != 1) {
                throw new InvalidAuditFilterException("MSG06");
            }
            direction = switch (sort.getFirst()) {
                case "createdAt", "createdAt,asc" -> Sort.Direction.ASC;
                case "createdAt,desc" -> Sort.Direction.DESC;
                default -> throw new InvalidAuditFilterException("MSG06");
            };
        }
        AuditAction selectedAction;
        try {
            selectedAction = action == null ? null : AuditAction.valueOf(action);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidAuditFilterException("MSG06");
        }
        LocalDate first = null;
        LocalDate last = null;
        if (from != null || to != null) {
            if (from == null
                    || to == null
                    || !from.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")
                    || !to.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                throw new InvalidAuditFilterException("MSG39");
            }
            try {
                first = LocalDate.parse(from, DATE);
                last = LocalDate.parse(to, DATE);
            } catch (DateTimeException invalid) {
                throw new InvalidAuditFilterException("MSG39");
            }
            if (first.isAfter(last) || last.isAfter(LocalDate.now(clock.withZone(ZONE)))) {
                throw new InvalidAuditFilterException("MSG39");
            }
        }
        var lower = first == null ? null : first.atStartOfDay(ZONE).toInstant();
        var upper = last == null ? null : last.plusDays(1).atStartOfDay(ZONE).toInstant();
        String text = actor == null ? "" : actor.trim().toLowerCase(Locale.ROOT);
        String pattern = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var pageable =
                PageRequest.of(page, size, Sort.by(direction, "createdAt").and(Sort.by("id")));
        Specification<AuditLogEntry> filters = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!text.isEmpty()) {
                predicates.add(cb.like(cb.lower(root.get("actorEmail")), pattern, '\\'));
            }
            if (selectedAction != null) {
                predicates.add(cb.equal(root.get("action"), selectedAction));
            }
            if (lower != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), lower));
                predicates.add(cb.lessThan(root.get("createdAt"), upper));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        var entries = DistantPages.find(pageable, p -> repository.findAll(filters, p));
        var names = findTargetNames(entries);
        return entries.map(entry -> mapper.toResponse(entry, resourceName(entry, names.get(entry.getTargetType()))));
    }

    private Map<String, Map<UUID, String>> findTargetNames(Page<AuditLogEntry> entries) {
        Map<String, Set<UUID>> idsByType = new HashMap<>();
        for (var entry : entries) {
            String type = entry.getTargetType();
            if (AuditTargetNameRepository.supports(type)) {
                idsByType.computeIfAbsent(type, ignored -> new HashSet<>()).add(entry.getTargetId());
            }
        }
        Map<String, Map<UUID, String>> names = new HashMap<>();
        idsByType.forEach((type, ids) -> names.put(type, targets.findNames(type, ids)));
        return names;
    }

    private static String resourceName(AuditLogEntry entry, Map<UUID, String> names) {
        // An unsupported type must never fall back to details, especially a private chat session.
        if (names == null) {
            return null;
        }
        String current = names.get(entry.getTargetId());
        var details = entry.getDetails();
        if (current != null || details == null) {
            return current;
        }
        if (details.get("name") instanceof String name && !name.isBlank()) {
            return name;
        }
        return details.get("title") instanceof String title && !title.isBlank() ? title : null;
    }
}
