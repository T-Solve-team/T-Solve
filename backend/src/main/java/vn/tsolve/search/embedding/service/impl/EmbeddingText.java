package vn.tsolve.search.embedding.service.impl;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import vn.tsolve.search.scope.entity.SearchTicket;

public final class EmbeddingText {
    private EmbeddingText() {}

    static String of(SearchTicket ticket) {
        return of(
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getSymptoms(),
                ticket.getRootCause(),
                ticket.getResolutionSteps(),
                ticket.getWorkaround());
    }

    public static String of(String... parts) {
        return Stream.of(parts)
                .filter(Objects::nonNull)
                .filter(section -> !section.isBlank())
                .collect(Collectors.joining("\n"));
    }
}
