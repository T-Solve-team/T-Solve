package vn.tsolve.search.query.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.search.query.dto.RankFilter;
import vn.tsolve.search.query.mapper.TicketSearchResultMapper;
import vn.tsolve.search.query.repository.TicketRankingRepository;
import vn.tsolve.search.scope.service.VisibleScope.Scope;

class TicketRankingServiceImplTest {
    private static final UUID WRITER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID DEPARTMENT = UUID.fromString("80000000-0000-0000-0000-000000000001");
    private static final UUID PROJECT = UUID.fromString("70000000-0000-0000-0000-000000000001");

    private final EmbeddingClient embeddings = mock(EmbeddingClient.class);
    private final TicketRankingRepository repository = mock(TicketRankingRepository.class);
    private final TicketSearchResultMapper mapper = mock(TicketSearchResultMapper.class);
    private final TicketRankingServiceImpl service = new TicketRankingServiceImpl(embeddings, repository, mapper, 0.5);
    private final PageRequest paging = PageRequest.of(0, 20);
    private final RankFilter filter = RankFilter.NONE;
    private final Scope scope = new Scope(Set.of(7L), Set.of(), Set.of(), Optional.empty());

    @Test
    void fallsBackToKeywordWhenOllamaFails_AC_007_2() {
        when(embeddings.embed(List.of("query text"))).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            throw new AiUnavailableException();
        });
        when(repository.keyword(
                        Set.of(7L),
                        Set.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null,
                        null,
                        null,
                        "%50\\%\\_off\\\\%",
                        paging))
                .thenReturn(Page.empty(paging));

        var result = service.rank("query text", "50%_off\\", filter, scope, paging);

        assertThat(result.isFallback()).isTrue();
        assertThat(result.page()).isEmpty();
        verify(repository)
                .keyword(
                        Set.of(7L),
                        Set.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null,
                        null,
                        null,
                        "%50\\%\\_off\\\\%",
                        paging);
        verifyNoInteractions(mapper);
    }

    @ParameterizedTest
    @MethodSource("rankings")
    void sendsOnlyQueryAndUsesSemanticCutOffWithTheScopeAndFilters_AC_007_1_AC_007_3_AC_007_9(
            Scope callerScope, RankFilter callerFilter, Forwarded forwarded) {
        when(embeddings.embed(List.of("query"))).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            return List.of(new float[] {1, 0});
        });
        when(repository.semantic(
                        forwarded.departments(),
                        forwarded.projects(),
                        forwarded.department(),
                        forwarded.project(),
                        forwarded.source(),
                        forwarded.status(),
                        forwarded.scope(),
                        forwarded.mine(),
                        forwarded.writer(),
                        forwarded.from(),
                        forwarded.to(),
                        "[1.0,0.0]",
                        0.5,
                        paging))
                .thenReturn(Page.empty(paging));

        var result = service.rank("query", "keyword", callerFilter, callerScope, paging);

        assertThat(result.isFallback()).isFalse();
        assertThat(result.page()).isEmpty();
        verify(embeddings).embed(List.of("query"));
        verify(repository)
                .semantic(
                        forwarded.departments(),
                        forwarded.projects(),
                        forwarded.department(),
                        forwarded.project(),
                        forwarded.source(),
                        forwarded.status(),
                        forwarded.scope(),
                        forwarded.mine(),
                        forwarded.writer(),
                        forwarded.from(),
                        forwarded.to(),
                        "[1.0,0.0]",
                        0.5,
                        paging);
    }

    private static Stream<Arguments> rankings() {
        return Stream.of(
                Arguments.of(
                        new Scope(Set.of(7L), Set.of(), Set.of(), Optional.empty()),
                        RankFilter.NONE,
                        new Forwarded(Set.of(7L), Set.of(), null, null, null, null, null, false, null, null, null)),
                // a caller with Projects but no Departments, and every filter given
                Arguments.of(
                        new Scope(Set.of(), Set.of(), Set.of(1L), Optional.of(WRITER_ID)),
                        new RankFilter(
                                DEPARTMENT,
                                PROJECT,
                                "CSV",
                                "PUBLISHED",
                                "COMPANY",
                                true,
                                LocalDate.of(2026, 10, 1),
                                LocalDate.of(2026, 10, 2)),
                        new Forwarded(
                                Set.of(),
                                Set.of(1L),
                                DEPARTMENT.toString(),
                                PROJECT.toString(),
                                "CSV",
                                "PUBLISHED",
                                "COMPANY",
                                true,
                                WRITER_ID.toString(),
                                "2026-10-01",
                                "2026-10-02")));
    }

    /** What the ranking repository is expected to be called with. */
    private record Forwarded(
            Set<Long> departments,
            Set<Long> projects,
            String department,
            String project,
            String source,
            String status,
            String scope,
            boolean mine,
            String writer,
            String from,
            String to) {}
}
