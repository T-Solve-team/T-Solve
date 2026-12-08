package vn.tsolve.ticket.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.ticket.entity.TicketReport;

public interface TicketReportRepository extends JpaRepository<TicketReport, UUID> {

    interface ReportRow {
        String getReporter();

        Instant getReportedAt();

        String getReason();
    }

    @Query(
            value = """
            select coalesce(u.full_name, u.email, cast(r.reporter_id as text)) as reporter,
                   r.reported_at as reportedAt,
                   r.reason as reason
            from ticket_report r
            left join app_user u on u.id = r.reporter_id
            where r.ticket_id = :ticketId
            order by r.reported_at desc, r.ticket_report_id desc
            """,
            nativeQuery = true)
    List<ReportRow> findReportsForTicket(@Param("ticketId") UUID ticketId);
}
