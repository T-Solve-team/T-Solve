package vn.tsolve.search.list.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import vn.tsolve.search.scope.entity.SearchTicket;

class TicketSummaryMapperTest {
    @Test
    void mapsOnlyPublicIdsAndJiraKeyWithNullDueDate_AC_006_5_AC_006_6_AC_006_7() {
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
        var row = Mappers.getMapper(TicketSummaryMapper.class).toResponse(ticket);
        assertThat(row.ticketId()).isEqualTo(publicId);
        assertThat(row.sourceTicketId()).isEqualTo("ITSUP-1");
        assertThat(row.project().projectId()).isEqualTo(projectId);
        assertThat(row.project().name()).isEqualTo("ITSUP");
        assertThat(row.department().departmentId()).isEqualTo(departmentId);
        assertThat(row.department().name()).isEqualTo("IT");
        assertThat(row.reviewDueDate()).isNull();
        assertThat(row.updatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void mapsAbsentFeedbackToZeroCountAndNullRate_AC_006_5() {
        SearchTicket ticket = mock(SearchTicket.class);
        when(ticket.getHelpfulRate()).thenReturn(null);

        var row = Mappers.getMapper(TicketSummaryMapper.class).toResponse(ticket);

        assertThat(row.ratingCount()).isZero();
        assertThat(row.helpfulRate()).isNull();
    }

    @Test
    void mapsStoredScopeAndFeedbackStats_AC_006_5() {
        SearchTicket ticket = mock(SearchTicket.class);
        when(ticket.getSolutionScope()).thenReturn("PROJECT");
        when(ticket.getHelpfulRate()).thenReturn(67);
        when(ticket.getRatingCount()).thenReturn(3L);

        var row = Mappers.getMapper(TicketSummaryMapper.class).toResponse(ticket);

        assertThat(row.solutionScope()).isEqualTo("PROJECT");
        assertThat(row.helpfulRate()).isEqualTo(67);
        assertThat(row.ratingCount()).isEqualTo(3);
    }

    @Test
    void mapsTheReviewDueDateToItsStartInVietnam_AC_006_7_BUG_401() {
        SearchTicket ticket = mock(SearchTicket.class);
        when(ticket.getReviewDueDate()).thenReturn(LocalDate.of(2026, 11, 26));

        var row = Mappers.getMapper(TicketSummaryMapper.class).toResponse(ticket);

        assertThat(row.reviewDueDate()).isEqualTo(Instant.parse("2026-11-25T17:00:00Z"));
    }
}
