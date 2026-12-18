package vn.tsolve.search.query.dto;

import java.time.LocalDate;
import java.util.UUID;

public record RankFilter(
        UUID departmentId,
        UUID projectId,
        String source,
        String status,
        String scope,
        boolean mine,
        LocalDate resolvedFrom,
        LocalDate resolvedTo) {
    public static final RankFilter NONE = new RankFilter(null, null, null, null, null, false, null, null);
}
