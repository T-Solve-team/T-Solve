package vn.tsolve.ticket.mapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import vn.tsolve.ticket.dto.TicketReviewView.Department;
import vn.tsolve.ticket.dto.TicketReviewView.Detail;
import vn.tsolve.ticket.dto.TicketReviewView.Evidence;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.Report;
import vn.tsolve.ticket.dto.TicketReviewView.ReviewText;
import vn.tsolve.ticket.dto.TicketReviewView.VersionSummary;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketEvidence;

@Mapper
public interface TicketReviewMapper {

    @Mapping(target = "filename", source = "fileName")
    @Mapping(target = "sizeBytes", source = "fileSize")
    @Mapping(target = "url", expression = "java(evidenceUrl(file))")
    Evidence evidence(TicketEvidence file);

    default String evidenceUrl(TicketEvidence file) {
        return "/api/v1/tickets/" + file.getTicketId() + "/evidence/" + file.getId() + "/file";
    }

    @Mapping(target = "ticketId", source = "ticket.id")
    @Mapping(target = "sourceTicketId", source = "ticket.ticketId")
    @Mapping(target = "description", source = "ticket.description", defaultExpression = "java(\"\")")
    @Mapping(target = "updateAssigneeId", source = "ticket.updateAssigneeId")
    @Mapping(target = "authorId", source = "ticket.writerId")
    @Mapping(target = "authorName", source = "ticket.writer")
    @Mapping(target = "reviewDueDate", source = "reviewDueDate")
    @Mapping(target = "version", source = "ticket.version")
    @Mapping(target = "replacesTicketId", source = "ticket.replacesTicketId")
    Detail detail(
            Ticket ticket,
            Project project,
            Department department,
            OffsetDateTime reviewDueDate,
            List<Evidence> evidence,
            String lastReviewComment,
            String lastReviewerName,
            boolean canDecide,
            List<Report> reports,
            UUID replacedByTicketId,
            List<VersionSummary> versions,
            long useCount);

    ReviewText reviewText(Ticket ticket);
}
