package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import vn.tsolve.analytics.dto.AuditEntryResponse;
import vn.tsolve.analytics.entity.AuditLogEntry;
import vn.tsolve.analytics.exception.InvalidAuditFilterException;
import vn.tsolve.analytics.mapper.AuditEntryMapper;
import vn.tsolve.analytics.repository.AuditLogEntryRepository;
import vn.tsolve.analytics.repository.AuditTargetNameRepository;
import vn.tsolve.analytics.service.impl.AuditLogServiceImpl;
import vn.tsolve.common.audit.AuditAction;

class AuditLogServiceImplTest {
    private final AuditLogEntryRepository repository = mock(AuditLogEntryRepository.class);
    private final AuditTargetNameRepository targets = mock(AuditTargetNameRepository.class);
    private final AuditEntryMapper mapper = Mappers.getMapper(AuditEntryMapper.class);
    private AuditLogServiceImpl service;

    @BeforeEach
    void setUp() {
        var beans = new StaticListableBeanFactory();
        beans.addBean("clock", Clock.fixed(Instant.parse("2026-11-06T18:00:00Z"), ZoneOffset.UTC));
        service = new AuditLogServiceImpl(repository, targets, mapper, beans.getBeanProvider(Clock.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchesDistinctIdsOncePerSupportedTypeOnThePage_AC_003_10_BUG_821() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var ticket = entry("TICKET", first);
        var entries = List.of(
                ticket,
                entry("USER", first),
                entry("TICKET", second),
                ticket,
                entry("chat_session", first),
                entry("JIRA_MAPPING", first),
                entry("UNKNOWN", first));
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(entries));
        when(targets.findNames("TICKET", Set.of(first, second))).thenReturn(Map.of(first, "SUP-1", second, "SUP-2"));
        when(targets.findNames("USER", Set.of(first))).thenReturn(Map.of(first, "Lan"));

        assertThat(service.findEntries(null, null, null, null, 0, 20, List.of()))
                .extracting(AuditEntryResponse::resourceName)
                .containsExactly("SUP-1", "Lan", "SUP-2", "SUP-1", null, null, null);
        verify(targets).findNames("TICKET", Set.of(first, second));
        verify(targets).findNames("USER", Set.of(first));
        verifyNoMoreInteractions(targets);
    }

    @Test
    @SuppressWarnings("unchecked")
    void skipsLookupsForAnEmptyPage_AC_003_10_BUG_821() {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());
        assertThat(service.findEntries(null, null, null, null, 0, 20, List.of()))
                .isEmpty();
        verifyNoInteractions(targets);
    }

    private static AuditLogEntry entry(String type, UUID id) {
        var entry = mock(AuditLogEntry.class);
        when(entry.getTargetType()).thenReturn(type);
        when(entry.getTargetId()).thenReturn(id);
        return entry;
    }

    @ParameterizedTest
    @MethodSource("supportedSorts")
    @SuppressWarnings("unchecked")
    void acceptsSupportedSortsAndDefaultTieBreakerWithNoFilterPredicates_AC_003_2(
            List<String> sort, Sort.Order primaryOrder) {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());
        service.findEntries(null, null, null, null, 0, 20, sort);
        ArgumentCaptor<Specification<AuditLogEntry>> spec = ArgumentCaptor.forClass(Specification.class);
        var paging = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(spec.capture(), paging.capture());
        assertThat(paging.getValue().getPageSize()).isEqualTo(20);
        assertThat(paging.getValue().getSort()).containsExactly(primaryOrder, Sort.Order.asc("id"));

        Root<AuditLogEntry> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Predicate combined = mock(Predicate.class);
        when(cb.and(new Predicate[0])).thenReturn(combined);
        assertThat(spec.getValue().toPredicate(root, query, cb)).isSameAs(combined);
        verify(cb).and(new Predicate[0]);
        verifyNoMoreInteractions(cb);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "NULL,2026-11-07",
                "2026-11-07,NULL",
                "2026-02-30,2026-11-07",
                "2026-1-01,2026-11-07",
                "bad,2026-11-07",
                "2026-11-07,bad",
                "2026-11-07,2026-11-06",
                "2026-11-07,2026-11-08",
                "'',2026-11-07",
                "2026-11-07T00:00:00Z,2026-11-07"
            },
            nullValues = "NULL")
    void rejectsInvalidDates_AC_003_6(String from, String to) {
        assertThatThrownBy(() -> service.findEntries(null, null, from, to, 0, 20, List.of()))
                .isInstanceOfSatisfying(InvalidAuditFilterException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG39"));
        verifyNoInteractions(repository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void buildsFilterPredicatesForTodayInVietnamAndMapsEntry_AC_003_3_AC_003_4_AC_003_5_AC_003_6() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000091");
        UUID targetId = UUID.fromString("00000000-0000-0000-0000-000000000092");
        Instant createdAt = Instant.parse("2026-11-06T18:00:00Z");
        AuditLogEntry entry = mock(AuditLogEntry.class);
        when(entry.getId()).thenReturn(id);
        when(entry.getCreatedAt()).thenReturn(createdAt);
        when(entry.getActorEmail()).thenReturn("admin@test.vn");
        when(entry.getAction()).thenReturn(AuditAction.APPROVE);
        when(entry.getTargetType()).thenReturn("TICKET");
        when(entry.getTargetId()).thenReturn(targetId);
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entry)));

        var result =
                service.findEntries("  Admin\\a%b_@Test.vn  ", "APPROVE", "2026-11-07", "2026-11-07", 0, 20, List.of());

        assertThat(result.getContent())
                .containsExactly(new AuditEntryResponse(
                        id, createdAt, "admin@test.vn", AuditAction.APPROVE, "TICKET", targetId, null, null));
        ArgumentCaptor<Specification<AuditLogEntry>> spec = ArgumentCaptor.forClass(Specification.class);
        verify(repository).findAll(spec.capture(), any(Pageable.class));

        Root<AuditLogEntry> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Path<String> actorPath = mock(Path.class);
        Path<Object> actionPath = mock(Path.class);
        Path<Instant> createdAtPath = mock(Path.class);
        Expression<String> loweredActor = mock(Expression.class);
        Predicate actorPredicate = mock(Predicate.class);
        Predicate actionPredicate = mock(Predicate.class);
        Predicate lowerPredicate = mock(Predicate.class);
        Predicate upperPredicate = mock(Predicate.class);
        Predicate combined = mock(Predicate.class);
        when(root.<String>get("actorEmail")).thenReturn(actorPath);
        when(root.get("action")).thenReturn(actionPath);
        when(root.<Instant>get("createdAt")).thenReturn(createdAtPath);
        when(cb.lower(actorPath)).thenReturn(loweredActor);
        when(cb.like(loweredActor, "%admin\\\\a\\%b\\_@test.vn%", '\\')).thenReturn(actorPredicate);
        when(cb.equal(actionPath, AuditAction.APPROVE)).thenReturn(actionPredicate);
        when(cb.greaterThanOrEqualTo(createdAtPath, Instant.parse("2026-11-06T17:00:00Z")))
                .thenReturn(lowerPredicate);
        when(cb.lessThan(createdAtPath, Instant.parse("2026-11-07T17:00:00Z"))).thenReturn(upperPredicate);
        when(cb.and(actorPredicate, actionPredicate, lowerPredicate, upperPredicate))
                .thenReturn(combined);

        assertThat(spec.getValue().toPredicate(root, query, cb)).isSameAs(combined);
    }

    @ParameterizedTest
    @MethodSource("invalidActionPagingOrSort")
    void rejectsInvalidActionPagingOrSort_AC_003_7(String action, int page, int size, List<String> sort) {
        assertThatThrownBy(() -> service.findEntries(null, action, null, null, page, size, sort))
                .isInstanceOfSatisfying(InvalidAuditFilterException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(repository);
    }

    private static Stream<Arguments> supportedSorts() {
        return Stream.of(
                Arguments.of(null, Sort.Order.desc("createdAt")),
                Arguments.of(List.of(), Sort.Order.desc("createdAt")),
                Arguments.of(List.of("createdAt"), Sort.Order.asc("createdAt")),
                Arguments.of(List.of("createdAt,asc"), Sort.Order.asc("createdAt")),
                Arguments.of(List.of("createdAt,desc"), Sort.Order.desc("createdAt")));
    }

    private static Stream<Arguments> invalidActionPagingOrSort() {
        return Stream.of(
                Arguments.of("approve", 0, 20, List.of()),
                Arguments.of("", 0, 20, List.of()),
                Arguments.of("UNKNOWN", 0, 20, List.of()),
                Arguments.of(null, 0, 20, List.of("id")),
                Arguments.of(null, 0, 20, List.of("createdAt,ASC")),
                Arguments.of(null, 0, 20, List.of("createdAt,desc,extra")),
                Arguments.of(null, 0, 20, List.of("")),
                Arguments.of(null, 0, 20, List.of("actor,asc")),
                Arguments.of(null, -1, 20, List.of()),
                Arguments.of(null, 0, 0, List.of()),
                Arguments.of(null, 0, 101, List.of()),
                Arguments.of(null, 0, 20, List.of("createdAt", "createdAt,desc")));
    }
}
