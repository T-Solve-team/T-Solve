package vn.tsolve.search.list.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;
import vn.tsolve.search.scope.entity.SearchTicket;

class TicketSummaryMapperTest {
    private final TicketSummaryMapper mapper = Mappers.getMapper(TicketSummaryMapper.class);

    @ParameterizedTest
    @MethodSource("tickets")
    void mapsOnlyPublicIdsJiraKeyStoredScopeFeedbackStatsAndTheDueDateInVietnam_AC_006_5_AC_006_6_AC_006_7_BUG_401(
            LocalDate reviewDueDate,
            Instant expectedDueDate,
            String solutionScope,
            Integer helpfulRate,
            long ratingCount) {
        SearchTicket ticket = mock(SearchTicket.class);
        UUID publicId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        Instant updatedAt = Instant.parse("2026-11-01T00:00:00Z");
        when(ticket.getPublicId()).thenReturn(publicId);
        when(ticket.getSourceTicketId()).thenReturn("ITSUP-1");
        when(ticket.getTitle()).thenReturn("VPN");
        when(ticket.getSource()).thenReturn("CSV");
        when(ticket.getStatus()).thenReturn("PUBLISHED");
        when(ticket.getProjectPublicId()).thenReturn(projectId);
        when(ticket.getProjectName()).thenReturn("ITSUP");
        when(ticket.getDepartmentPublicId()).thenReturn(departmentId);
        when(ticket.getDepartmentName()).thenReturn("IT");
        when(ticket.getUpdatedAt()).thenReturn(updatedAt);
        when(ticket.getReviewDueDate()).thenReturn(reviewDueDate);
        when(ticket.getSolutionScope()).thenReturn(solutionScope);
        when(ticket.getHelpfulRate()).thenReturn(helpfulRate);
        when(ticket.getRatingCount()).thenReturn(ratingCount);

        var row = mapper.toResponse(ticket);

        assertThat(row.ticketId()).isEqualTo(publicId);
        assertThat(row.sourceTicketId()).isEqualTo("ITSUP-1");
        assertThat(row.project().projectId()).isEqualTo(projectId);
        assertThat(row.project().name()).isEqualTo("ITSUP");
        assertThat(row.department().departmentId()).isEqualTo(departmentId);
        assertThat(row.department().name()).isEqualTo("IT");
        assertThat(row.reviewDueDate()).isEqualTo(expectedDueDate);
        assertThat(row.updatedAt()).isEqualTo(updatedAt);
        assertThat(row.solutionScope()).isEqualTo(solutionScope);
        assertThat(row.helpfulRate()).isEqualTo(helpfulRate);
        assertThat(row.ratingCount()).isEqualTo(ratingCount);
        assertThat(mapper.toResponse(null)).isNull();
    }

    private static Stream<Arguments> tickets() {
        return Stream.of(
                Arguments.of(null, null, null, null, 0L),
                Arguments.of(LocalDate.of(2026, 11, 26), Instant.parse("2026-11-25T17:00:00Z"), "PROJECT", 67, 3L));
    }
}
