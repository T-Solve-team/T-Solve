package vn.tsolve.search.list.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.search.list.dto.SolutionFilterOptionsResponse;
import vn.tsolve.search.list.dto.TicketListQuery;
import vn.tsolve.search.list.dto.TicketSummaryResponse;
import vn.tsolve.search.list.mapper.TicketSummaryMapper;
import vn.tsolve.search.list.repository.TicketListRepository;
import vn.tsolve.search.list.repository.TicketListRepository.FilterOption;
import vn.tsolve.search.scope.dto.TicketDepartmentRef;
import vn.tsolve.search.scope.dto.TicketProjectRef;
import vn.tsolve.search.scope.entity.SearchTicket;
import vn.tsolve.search.scope.service.VisibleScope;

class TicketListServiceImplTest {
    private static final UUID WRITER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID PROJECT_A = UUID.fromString("70000000-0000-0000-0000-00000000000a");
    private static final UUID PROJECT_B = UUID.fromString("70000000-0000-0000-0000-00000000000b");
    private static final UUID PROJECT_C = UUID.fromString("70000000-0000-0000-0000-00000000000c");
    private static final UUID DEPARTMENT_IT = UUID.fromString("80000000-0000-0000-0000-000000000001");
    private static final UUID DEPARTMENT_SUPPORT = UUID.fromString("80000000-0000-0000-0000-000000000002");

    private final TicketListRepository repository = mock(TicketListRepository.class);
    private final VisibleScope visibleScope = mock(VisibleScope.class);
    private final TicketSummaryMapper mapper = mock(TicketSummaryMapper.class);
    private final TSolveUser user = new TSolveUser(UUID.randomUUID(), "resolver@example.test", "Resolver", Set.of());
    private final TicketListServiceImpl service = new TicketListServiceImpl(repository, visibleScope, mapper);

    @BeforeEach
    void scope() {
        when(visibleScope.of(user))
                .thenReturn(new VisibleScope.Scope(Set.of(1L), Set.of(7L), Set.of(7L), Optional.of(WRITER_ID)));
    }

    @Test
    void queriesVisibleTicketsEvenWithoutMembershipOrWriter_AC_006_1() {
        when(visibleScope.of(user)).thenReturn(VisibleScope.Scope.empty());
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation ->
                        org.springframework.data.domain.Page.empty(invocation.getArgument(1, Pageable.class)));
        var page = service.list(user, query(null, null, null, null, 2, 10, null));
        assertThat(page.getNumber()).isEqualTo(2);
        assertThat(page.getSize()).isEqualTo(10);
        assertThat(page.getContent()).isEmpty();
        verify(repository).findAll(any(Specification.class), any(Pageable.class));
    }

    @ParameterizedTest
    @MethodSource("validSortEntries")
    void defaultsToPageZeroOf20AndAcceptsSortPairsWithOneFinalIdTieBreaker_AC_006_3_AC_006_7_BUG_149_BUG_401(
            String sort, Sort expected) {
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<SearchTicket>(List.of()));
        service.list(user, query(null, null, null, null, null, null, sort));
        ArgumentCaptor<Pageable> paging = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), paging.capture());
        assertThat(paging.getValue().getPageNumber()).isZero();
        assertThat(paging.getValue().getPageSize()).isEqualTo(20);
        assertThat(paging.getValue().getSort()).isEqualTo(expected);
    }

    private static Stream<Arguments> validSortEntries() {
        Sort titleUpdated = Sort.by(Sort.Order.asc("title"), Sort.Order.desc("updatedAt"), Sort.Order.desc("id"));
        return Stream.of(
                Arguments.of(null, Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"))),
                Arguments.of("title,asc,updatedAt,desc", titleUpdated),
                Arguments.of("title,asc", Sort.by(Sort.Order.asc("title"), Sort.Order.desc("id"))),
                Arguments.of(
                        "project,desc,sourceTicketId,asc,title,desc",
                        Sort.by(
                                Sort.Order.desc("projectName"), Sort.Order.asc("sourceTicketId"),
                                Sort.Order.desc("title"), Sort.Order.desc("id"))),
                // BUG-401: reviewDueDate sorts where it stands instead of being skipped.
                Arguments.of("reviewDueDate,asc", Sort.by(Sort.Order.asc("reviewDueDate"), Sort.Order.desc("id"))),
                Arguments.of(
                        "reviewDueDate,desc,title,asc,updatedAt,desc",
                        Sort.by(Sort.Order.desc("reviewDueDate")).and(titleUpdated)),
                Arguments.of(
                        "title,asc,reviewDueDate,asc,updatedAt,desc",
                        Sort.by(
                                Sort.Order.asc("title"), Sort.Order.asc("reviewDueDate"),
                                Sort.Order.desc("updatedAt"), Sort.Order.desc("id"))),
                Arguments.of(
                        "reviewDueDate,asc,reviewDueDate,desc",
                        Sort.by(
                                Sort.Order.asc("reviewDueDate"),
                                Sort.Order.desc("reviewDueDate"),
                                Sort.Order.desc("id"))));
    }

    @ParameterizedTest
    @MethodSource("contractFilters")
    void appliesEveryContractFilterValueWithinTicketVisibilityAndMapsTheRows_AC_006_4_AC_006_9_AC_005_1(
            TicketListQuery filters) {
        SearchTicket ticket = mock(SearchTicket.class);
        TicketSummaryResponse response = mock(TicketSummaryResponse.class);
        when(mapper.toResponse(ticket)).thenReturn(response);
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ticket)));

        Page<TicketSummaryResponse> page = service.list(user, filters);

        assertThat(page.getContent()).containsExactly(response);
        verify(visibleScope).of(user);
        verify(repository).findAll(any(Specification.class), any(Pageable.class));
    }

    private static Stream<TicketListQuery> contractFilters() {
        List<TicketListQuery> rows = new ArrayList<>();
        rows.add(query(null, UUID.randomUUID().toString(), null, null, null, null, null));
        rows.add(new TicketListQuery(
                "x".repeat(100), null, PROJECT_A.toString().toUpperCase(), null, null, null, null, null, null, null));
        for (String source : List.of("SOLUTION_FORM", "JIRA_IMPORT", "CSV", "MANUAL", "UPDATE")) {
            rows.add(query(null, null, source, null, null, null, null));
        }
        for (String status : List.of(
                "DRAFT",
                "PENDING_REVIEW",
                "CHANGES_REQUESTED",
                "PUBLISHED",
                "REJECTED",
                "UNPUBLISHED",
                "EXPIRED",
                "NEEDS_UPDATE")) {
            rows.add(query(null, null, null, status, null, null, null));
        }
        for (String scope : List.of("DEPARTMENT", "COMPANY", "PROJECT")) {
            rows.add(new TicketListQuery(null, null, null, null, null, scope, null, null, null, null));
        }
        for (String mine : List.of("true", "false")) {
            rows.add(new TicketListQuery(null, null, null, null, null, null, mine, null, null, null));
        }
        return rows.stream();
    }

    @ParameterizedTest
    @MethodSource("invalidQueries")
    void rejectsInvalidQueriesBeforeScopeOrDatabase_AC_006_9_BUG_149(
            TicketListQuery query, String code, String field, Map<String, Object> params) {
        assertThatThrownBy(() -> service.list(user, query)).isInstanceOfSatisfying(CodedException.class, error -> {
            assertThat(error.getCode()).isEqualTo(code);
            assertThat(error.getField()).isEqualTo(field);
            assertThat(error.getParams()).containsAllEntriesOf(params);
        });
        verifyNoInteractions(visibleScope, repository, mapper);
    }

    private static Stream<Arguments> invalidQueries() {
        List<Arguments> rows = new ArrayList<>();
        rows.add(Arguments.of(
                query("x".repeat(101), null, null, null, null, null, null),
                "MSG02",
                "keyword",
                Map.of("max_length", 100)));
        List<TicketListQuery> invalid = new ArrayList<>(List.of(
                query(null, "bad", null, null, null, null, null),
                query(null, "1-1-1-1-1", null, null, null, null, null),
                new TicketListQuery(null, null, "invalid", null, null, null, null, null, null, null),
                query(null, null, "OTHER", null, null, null, null),
                query(null, null, null, "DEFERRED", null, null, null),
                new TicketListQuery(null, null, null, null, null, "PRIVATE", null, null, null, null),
                new TicketListQuery(null, null, null, null, null, null, "yes", null, null, null),
                new TicketListQuery(null, null, null, null, null, null, "", null, null, null),
                query(null, null, null, null, -1, null, null),
                query(null, null, null, null, null, 0, null),
                query(null, null, null, null, null, 101, null)));
        for (String sort : List.of(
                "writer,asc",
                "updatedAt,sideways",
                "title,asc,desc",
                "title,asc,writer,desc",
                "title,asc,updatedAt,sideways",
                "title,ASC,updatedAt,desc",
                "title,asc,reviewDueDate,sideways",
                "title,asc,updatedAt",
                "title,asc,updatedAt,desc,project",
                "title,asc,,desc",
                "title,asc,updatedAt,",
                "title,asc,updatedAt,desc,",
                "title,asc,id,desc")) {
            invalid.add(query(null, null, null, null, null, null, sort));
        }
        invalid.forEach(query -> rows.add(Arguments.of(query, "MSG06", null, Map.of())));
        return rows.stream();
    }

    @Test
    void returnsEmptyPastJpaOffsetLimitWithCorrectTotal_AC_006_3() {
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenThrow(new IllegalArgumentException("Offset exceeds JPA limit"));
        when(repository.count(any(Specification.class))).thenReturn(3L);
        var page = service.list(user, query(null, null, null, null, Integer.MAX_VALUE, 100, null));
        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getNumber()).isEqualTo(Integer.MAX_VALUE);
        verify(repository).count(any(Specification.class));
    }

    @ParameterizedTest
    @MethodSource("filterOptionRows")
    void returnsEachProjectAndDepartmentOnceSortedByNameOrTwoEmptyLists_AC_013_1_AC_013_3(
            List<FilterOption> rows, SolutionFilterOptionsResponse expected) {
        when(repository.findFilterOptions(any(Specification.class))).thenReturn(rows);

        assertThat(service.filterOptions(user)).isEqualTo(expected);

        verify(visibleScope).of(user);
        verify(repository).findFilterOptions(any(Specification.class));
    }

    private static Stream<Arguments> filterOptionRows() {
        return Stream.of(
                Arguments.of(
                        List.of(
                                new FilterOption(PROJECT_B, "BETA", DEPARTMENT_SUPPORT, "Support"),
                                new FilterOption(PROJECT_A, "ALPHA", DEPARTMENT_IT, "IT"),
                                new FilterOption(PROJECT_C, "GAMMA", DEPARTMENT_IT, "IT")),
                        new SolutionFilterOptionsResponse(
                                List.of(
                                        new TicketProjectRef(PROJECT_A, "ALPHA"),
                                        new TicketProjectRef(PROJECT_B, "BETA"),
                                        new TicketProjectRef(PROJECT_C, "GAMMA")),
                                List.of(
                                        new TicketDepartmentRef(DEPARTMENT_IT, "IT"),
                                        new TicketDepartmentRef(DEPARTMENT_SUPPORT, "Support")))),
                Arguments.of(List.of(), new SolutionFilterOptionsResponse(List.of(), List.of())));
    }

    private static TicketListQuery query(
            String keyword, String department, String source, String status, Integer page, Integer size, String sort) {
        return new TicketListQuery(keyword, department, null, source, status, null, null, page, size, sort);
    }
}
