package vn.tsolve.ticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A report that a Published Solution is outdated or wrong (STORY-012, AC-012.1). */
@Entity
@Table(name = "ticket_report")
public class TicketReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "ticket_report_id")
    private UUID id;

    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    @Column(name = "reporter_id", nullable = false, updatable = false)
    private UUID reporterId;

    @Column(nullable = false, updatable = false, length = 1000)
    private String reason;

    @Column(name = "reported_at", nullable = false, updatable = false)
    private Instant reportedAt;

    protected TicketReport() {}

    public TicketReport(UUID ticketId, UUID reporterId, String reason, Instant reportedAt) {
        this.ticketId = ticketId;
        this.reporterId = reporterId;
        this.reason = reason;
        this.reportedAt = reportedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTicketId() {
        return ticketId;
    }

    public UUID getReporterId() {
        return reporterId;
    }

    public String getReason() {
        return reason;
    }

    public Instant getReportedAt() {
        return reportedAt;
    }
}
