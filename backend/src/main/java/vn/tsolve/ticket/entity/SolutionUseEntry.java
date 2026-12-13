package vn.tsolve.ticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "solution_use")
public class SolutionUseEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "solution_use_id")
    private UUID id;

    @Column(name = "issue_key", nullable = false, length = 50, unique = true)
    private String issueKey;

    @Column(name = "ticket_id", nullable = false)
    private UUID ticketId;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "used_at", nullable = false)
    private Instant usedAt;

    protected SolutionUseEntry() {}
}
