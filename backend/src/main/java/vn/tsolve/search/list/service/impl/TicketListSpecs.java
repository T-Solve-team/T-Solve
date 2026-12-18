package vn.tsolve.search.list.service.impl;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import vn.tsolve.search.list.dto.TicketListQuery;
import vn.tsolve.search.scope.entity.SearchTicket;
import vn.tsolve.search.scope.service.VisibleScope.Scope;

final class TicketListSpecs {
    private TicketListSpecs() {}

    static Specification<SearchTicket> latestVisible(Scope scope) {
        return visible(scope).and(latestVisibleVersion(scope));
    }

    static Specification<SearchTicket> visible(Scope scope) {
        return (ticket, query, builder) -> {
            // Keep the Solution scope rules in sync with TicketRankingRepository.FILTERS and Feedback's Published
            // check.
            Predicate usable = builder.or(
                    builder.equal(ticket.get("solutionScope"), "COMPANY"),
                    builder.and(
                            builder.equal(ticket.get("solutionScope"), "DEPARTMENT"),
                            ticket.get("departmentId").in(scope.departmentIds())),
                    builder.and(
                            builder.equal(ticket.get("solutionScope"), "PROJECT"),
                            ticket.get("projectId").in(scope.memberProjectIds())));
            Predicate searchableStatus = ticket.get("status").in("PUBLISHED", "NEEDS_UPDATE");
            Predicate writer = scope.writerId()
                    .map(writerId -> builder.equal(ticket.get("writerId"), writerId))
                    .orElseGet(builder::disjunction);
            return builder.and(
                    builder.equal(ticket.get("departmentStatus"), "ACTIVE"),
                    builder.or(
                            builder.and(searchableStatus, usable),
                            builder.and(
                                    builder.not(searchableStatus),
                                    builder.or(writer, ticket.get("projectId").in(scope.managedProjectIds())))));
        };
    }

    static Specification<SearchTicket> latestVisibleVersion(Scope scope) {
        Specification<SearchTicket> visibility = visible(scope);
        return (ticket, query, builder) -> {
            var higher = query.subquery(Integer.class);
            var newer = higher.from(SearchTicket.class);
            // Request filters can remove the latest visible version without bringing back an older one.
            higher.select(builder.literal(1))
                    .where(
                            builder.equal(newer.get("sourceTicketId"), ticket.get("sourceTicketId")),
                            builder.greaterThan(newer.<Integer>get("version"), ticket.get("version")),
                            visibility.toPredicate(newer, query, builder));
            return builder.not(builder.exists(higher));
        };
    }

    static Specification<SearchTicket> filters(TicketListQuery request, UUID department, UUID project, Scope scope) {
        return (ticket, query, builder) -> {
            List<Predicate> filters = new ArrayList<>();
            if (department != null) filters.add(builder.equal(ticket.get("departmentPublicId"), department));
            if (project != null) filters.add(builder.equal(ticket.get("projectPublicId"), project));
            if (request.source() != null) filters.add(builder.equal(ticket.get("source"), request.source()));
            if (request.status() != null) filters.add(builder.equal(ticket.get("status"), request.status()));
            if (request.scope() != null) filters.add(builder.equal(ticket.get("solutionScope"), request.scope()));
            if ("true".equals(request.mine())) {
                filters.add(scope.writerId()
                        .map(writerId -> builder.equal(ticket.get("writerId"), writerId))
                        .orElseGet(builder::disjunction));
            }
            String keyword = request.keyword();
            if (keyword != null && !keyword.isBlank()) {
                String escaped = keyword.strip()
                        .toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                List<Predicate> matches = new ArrayList<>();
                for (String field : List.of(
                        "sourceTicketId",
                        "title",
                        "description",
                        "symptoms",
                        "rootCause",
                        "resolutionSteps",
                        "workaround",
                        "scope")) {
                    matches.add(builder.like(builder.lower(ticket.get(field)), "%" + escaped + "%", '\\'));
                }
                filters.add(builder.or(matches.toArray(Predicate[]::new)));
            }
            return builder.and(filters.toArray(Predicate[]::new));
        };
    }
}
