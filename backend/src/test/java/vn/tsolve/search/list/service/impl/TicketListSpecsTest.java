package vn.tsolve.search.list.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import vn.tsolve.search.list.dto.TicketListQuery;
import vn.tsolve.search.scope.entity.SearchTicket;
import vn.tsolve.search.scope.service.VisibleScope.Scope;

/** Renders each predicate as text, so the tests read the exact condition the list query is built from. */
class TicketListSpecsTest {
    private static final UUID WRITER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID DEPARTMENT = UUID.fromString("80000000-0000-0000-0000-000000000001");
    private static final UUID PROJECT = UUID.fromString("70000000-0000-0000-0000-000000000001");
    private static final Scope WITH_WRITER = new Scope(Set.of(1L), Set.of(7L), Set.of(8L), Optional.of(WRITER));
    private static final Scope WITHOUT_WRITER = new Scope(Set.of(1L), Set.of(7L), Set.of(8L), Optional.empty());
    private static final List<String> KEYWORD_FIELDS = List.of(
            "sourceTicketId",
            "title",
            "description",
            "symptoms",
            "rootCause",
            "resolutionSteps",
            "workaround",
            "scope");

    private final Criteria criteria = new Criteria();
    private final Root<SearchTicket> ticket = criteria.root("ticket");
    private final CriteriaQuery<?> query = criteria.mock(CriteriaQuery.class, "query");
    private final CriteriaBuilder builder = criteria.mock(CriteriaBuilder.class, Criteria.BUILDER);

    @ParameterizedTest
    @MethodSource("scopesWithAndWithoutWriter")
    void showsSearchableTicketsTheCallerMayUseAndOtherStatusesOnlyToTheWriterOrManagers_AC_006_1_AC_006_2(
            Scope scope, boolean writer) {
        assertThat(String.valueOf(TicketListSpecs.visible(scope).toPredicate(ticket, query, builder)))
                .isEqualTo(visible("ticket", writer));
    }

    private static Stream<Arguments> scopesWithAndWithoutWriter() {
        return Stream.of(Arguments.of(WITH_WRITER, true), Arguments.of(WITHOUT_WRITER, false));
    }

    @ParameterizedTest
    @MethodSource("scopesWithAndWithoutWriter")
    void keepsOnlyTheHighestVersionOfAChainThatIsInScope_AC_006_13_AC_006_14(Scope scope, boolean writer) {
        var latest = TicketListSpecs.latestVisible(scope).toPredicate(ticket, query, builder);

        assertThat(String.valueOf(latest)).isEqualTo("and(" + visible("ticket", writer) + ",not(exists(higher)))");
        assertThat(criteria.where)
                .containsExactly("higher.select(literal(1)).where("
                        + "equal(newer.sourceTicketId,ticket.sourceTicketId),"
                        + "greaterThan(newer.version,ticket.version),"
                        + visible("newer", writer) + ")");
    }

    @ParameterizedTest
    @MethodSource("filterRequests")
    void combinesTheGivenFiltersWithAnd_AC_006_4(
            TicketListQuery request, UUID department, UUID project, Scope scope, String expected) {
        assertThat(String.valueOf(TicketListSpecs.filters(request, department, project, scope)
                        .toPredicate(ticket, query, builder)))
                .isEqualTo(expected);
    }

    private static Stream<Arguments> filterRequests() {
        String likes = KEYWORD_FIELDS.stream()
                .map(field -> "like(lower(ticket." + field + "),%50\\%\\_off\\\\%,\\)")
                .collect(Collectors.joining(",", "or(", ")"));
        return Stream.of(
                // a blank keyword and mine=false add nothing
                Arguments.of(filters("   ", null, null, null, "false"), null, null, WITH_WRITER, "and()"),
                Arguments.of(filters(null, null, null, null, null), null, null, WITH_WRITER, "and()"),
                // mine=true without a writer id matches nothing
                Arguments.of(filters(null, null, null, null, "true"), null, null, WITHOUT_WRITER, "and(disjunction())"),
                // the keyword is trimmed, lower-cased and escapes \, % and _
                Arguments.of(
                        filters("  50%_Off\\ ", "CSV", "PUBLISHED", "COMPANY", "true"),
                        DEPARTMENT,
                        PROJECT,
                        WITH_WRITER,
                        "and(equal(ticket.departmentPublicId," + DEPARTMENT + "),"
                                + "equal(ticket.projectPublicId," + PROJECT + "),"
                                + "equal(ticket.source,CSV),equal(ticket.status,PUBLISHED),"
                                + "equal(ticket.solutionScope,COMPANY),equal(ticket.writerId," + WRITER + "),"
                                + likes + ")"));
    }

    private static TicketListQuery filters(String keyword, String source, String status, String scope, String mine) {
        return new TicketListQuery(keyword, null, null, source, status, scope, mine, null, null, null);
    }

    private static String visible(String root, boolean withWriter) {
        String writer = withWriter ? "equal(" + root + ".writerId," + WRITER + ")" : "disjunction()";
        String searchable = root + ".status.in(PUBLISHED,NEEDS_UPDATE)";
        String usable = "or(equal(" + root + ".solutionScope,COMPANY),"
                + "and(equal(" + root + ".solutionScope,DEPARTMENT)," + root + ".departmentId.in([1])),"
                + "and(equal(" + root + ".solutionScope,PROJECT)," + root + ".projectId.in([8])))";
        return "and(equal(" + root + ".departmentStatus,ACTIVE),"
                + "or(and(" + searchable + "," + usable + "),"
                + "and(not(" + searchable + "),or(" + writer + "," + root + ".projectId.in([7])))))";
    }

    /** Mocks of the JPA Criteria API whose every Predicate, Expression and Path is named after how it was built. */
    private static final class Criteria implements Answer<Object> {
        static final String BUILDER = "$cb";

        final List<String> where = new ArrayList<>();

        @SuppressWarnings("unchecked")
        Root<SearchTicket> root(String name) {
            return mock(Root.class, name);
        }

        <T> T mock(Class<T> type, String name) {
            return Mockito.mock(type, Mockito.withSettings().name(name).defaultAnswer(this));
        }

        @Override
        public Object answer(InvocationOnMock call) throws Throwable {
            String method = call.getMethod().getName();
            String owner = Mockito.mockingDetails(call.getMock())
                    .getMockCreationSettings()
                    .getMockName()
                    .toString();
            if (call.getMethod().getParameterCount() == 0 && "toString".equals(method)) {
                return owner;
            }
            if (!call.getMethod().getReturnType().isInterface()) {
                return Mockito.RETURNS_DEFAULTS.answer(call);
            }
            String arguments =
                    Arrays.stream(call.getArguments()).map(String::valueOf).collect(Collectors.joining(","));
            String name =
                    switch (method) {
                        case "get" -> owner + "." + arguments;
                        case "from" -> "newer";
                        case "subquery" -> "higher";
                        default -> (BUILDER.equals(owner) ? "" : owner + ".") + method + "(" + arguments + ")";
                    };
            if ("where".equals(method)) {
                where.add(name);
            }
            return mock(call.getMethod().getReturnType(), name);
        }
    }
}
