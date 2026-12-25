package vn.tsolve.ticket.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import vn.tsolve.ticket.dto.TicketReviewView.Department;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;

class TicketReviewMapperTest {

    private final TicketReviewMapper reviewMapper = Mappers.getMapper(TicketReviewMapper.class);
    private final ImportPreviewMapper previewMapper = new ImportPreviewMapperImpl();

    @Test
    void handlesNullInputsAndNullDescriptionDefault() {
        assertThat(reviewMapper.evidence(null)).isNull();
        assertThat(reviewMapper.reviewText(null)).isNull();
        assertThat(reviewMapper.detail(null, null, null, null, null, null, null, false, null, null, null, 0L))
                .isNull();
        assertThat(previewMapper.toSummary(null)).isNull();
        assertThat(previewMapper.toResponse(null)).isNull();

        UUID projectId = new UUID(1, 1);
        Ticket noDescription = Ticket.imported(
                "MAP-1",
                projectId,
                TicketSource.CSV,
                null,
                "Title",
                null,
                "Writer",
                null,
                new Ticket.Solution(null, "Cause", "Steps", null, null));
        var detail = reviewMapper.detail(
                noDescription,
                new Project(projectId, "MAP"),
                new Department(new UUID(1, 2), "IT"),
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                0L);
        assertThat(detail.description()).isEmpty();
        assertThat(detail.evidence()).isNull();
        assertThat(detail.reports()).isNull();
        assertThat(detail.versions()).isNull();
    }
}
