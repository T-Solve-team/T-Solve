package vn.tsolve.search.query.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import vn.tsolve.search.query.repository.TicketRankingRepository.RankedRow;
import vn.tsolve.search.scope.dto.TicketDepartmentRef;
import vn.tsolve.search.scope.dto.TicketProjectRef;

class TicketSearchResultMapperTest {
    private final TicketSearchResultMapper mapper = Mappers.getMapper(TicketSearchResultMapper.class);

    @ParameterizedTest
    @CsvSource(
            value = {"null, null", "2026-10-01, 2026-10-01T00:00:00+07:00"},
            nullValues = "null")
    void mapsPublicIdsExcerptRatingsAndTheResolvedDateAtTheStartOfTheDayInVietnam_AC_007_4_AC_007_5(
            LocalDate resolvedDate, OffsetDateTime expectedResolvedAt) {
        RankedRow row = mock(RankedRow.class);
        UUID ticketId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        when(row.getTicketId()).thenReturn(ticketId);
        when(row.getTitle()).thenReturn("VPN");
        when(row.getProjectId()).thenReturn(projectId);
        when(row.getProjectName()).thenReturn("ITSUP");
        when(row.getDepartmentId()).thenReturn(departmentId);
        when(row.getDepartmentName()).thenReturn("IT");
        when(row.getStatus()).thenReturn("NEEDS_UPDATE");
        when(row.getSolutionScope()).thenReturn("COMPANY");
        when(row.getSymptoms()).thenReturn("  VPN\n\t fails ");
        when(row.getResolutionSteps()).thenReturn(" Restart   router ");
        when(row.getHelpfulRate()).thenReturn(75);
        when(row.getRatingCount()).thenReturn(4L);
        when(row.getResolvedDate()).thenReturn(resolvedDate);

        var result = mapper.toResponse(row);

        assertThat(result.ticketId()).isEqualTo(ticketId);
        assertThat(result.title()).isEqualTo("VPN");
        assertThat(result.project()).isEqualTo(new TicketProjectRef(projectId, "ITSUP"));
        assertThat(result.department()).isEqualTo(new TicketDepartmentRef(departmentId, "IT"));
        assertThat(result.status()).isEqualTo("NEEDS_UPDATE");
        assertThat(result.solutionScope()).isEqualTo("COMPANY");
        assertThat(result.excerpt()).isEqualTo("VPN fails Restart router");
        assertThat(result.helpfulRate()).isEqualTo(75);
        assertThat(result.ratingCount()).isEqualTo(4);
        assertThat(result.resolvedAt()).isEqualTo(expectedResolvedAt);
        assertThat(mapper.toResponse(null)).isNull();
    }
}
