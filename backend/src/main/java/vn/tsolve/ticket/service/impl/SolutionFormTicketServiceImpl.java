package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.ticket.dto.OpenableSolution;
import vn.tsolve.ticket.dto.SolutionFormSubmission;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.dto.SubmittedSolutionTicket;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.ProjectNotActiveException;
import vn.tsolve.ticket.exception.SolutionSectionRequiredException;
import vn.tsolve.ticket.exception.SolutionTooLongException;
import vn.tsolve.ticket.exception.TicketAlreadyExistsException;
import vn.tsolve.ticket.exception.TicketNotResubmittableException;
import vn.tsolve.ticket.repository.SolutionDraftRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.ticket.service.TicketOpenAccess;

@Service
public class SolutionFormTicketServiceImpl implements SolutionFormTicketService {

    /** The five sections together (jira-app AC-002.4, AC-002.5). */
    static final int MAX_SOLUTION_LENGTH = 10_000;

    /** The length of `ticket.title`. */
    static final int MAX_TITLE_LENGTH = 200;

    private final TicketRepository tickets;
    private final SolutionDraftRepository drafts;
    private final Clock clock;
    private final ReviewCalendar calendar;
    private final SolutionNotifier notifier;
    private final TicketOpenAccess openAccess;
    private final AuditService audit;

    public SolutionFormTicketServiceImpl(
            TicketRepository tickets,
            SolutionDraftRepository drafts,
            Clock clock,
            ReviewCalendar calendar,
            SolutionNotifier notifier,
            TicketOpenAccess openAccess,
            AuditService audit) {
        this.tickets = tickets;
        this.drafts = drafts;
        this.clock = clock;
        this.calendar = calendar;
        this.notifier = notifier;
        this.openAccess = openAccess;
        this.audit = audit;
    }

    @Override
    @Transactional
    public SubmittedSolutionTicket submit(SolutionFormSubmission submission) {
        SolutionSections sections = submission.sections();
        // Every submission is checked, so an empty Solution never reaches the Review Queue (AC-005.5).
        requireSections(sections);
        LocalDate today = calendar.dateOf(clock.instant());
        String title = title(submission.title(), submission.issueKey());
        UUID id = tickets.insertSolutionFormTicket(
                        submission.projectId(),
                        submission.issueKey(),
                        title,
                        submission.writerName(),
                        submission.writerId(),
                        blankToNull(sections.symptoms()),
                        sections.rootCause(),
                        sections.resolutionSteps(),
                        blankToNull(sections.workaround()),
                        blankToNull(sections.scopeOfApplicability()),
                        submission.solutionScope().name(),
                        today,
                        calendar.weekdays())
                .orElseThrow(() -> notCreated(submission.issueKey()));
        drafts.deleteDraft(submission.writerId(), submission.projectId(), submission.issueKey());
        recordSubmitted(submission, id, false);
        notifier.waitingReview(submission.projectId(), id, submission.issueKey(), title);
        return new SubmittedSolutionTicket(id, submission.issueKey(), TicketStatus.PENDING_REVIEW);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TicketStatus> findStatus(String issueKey) {
        return tickets.findStatusByTicketId(issueKey);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SolutionScope> findPublishedScope(String issueKey) {
        return tickets.findPublishedScopeByTicketId(issueKey);
    }

    // Only a usable Solution is shown as the source, and only to someone who may open it (jira-app AC-015.4).
    @Override
    @Transactional(readOnly = true)
    public Optional<OpenableSolution> findOpenableSolution(UUID accountId, UUID publicId) {
        return tickets.findForReviewDetail(publicId)
                .filter(ticket ->
                        ticket.getStatus() == TicketStatus.PUBLISHED || ticket.getStatus() == TicketStatus.NEEDS_UPDATE)
                .filter(ticket -> openAccess.mayOpen(accountId, ticket))
                .map(ticket -> new OpenableSolution(
                        ticket.getPublicId(), ticket.getTitle(), ticket.getStatus() == TicketStatus.NEEDS_UPDATE));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SolutionSections> findResubmittable(String issueKey, UUID writerId) {
        return tickets.findResubmittableSections(issueKey, writerId);
    }

    @Override
    @Transactional
    public SubmittedSolutionTicket resubmit(SolutionFormSubmission submission) {
        SolutionSections sections = submission.sections();
        // Checked as a first submission is, so a resubmission never puts an empty Solution back (AC-012.7).
        requireSections(sections);
        LocalDate today = calendar.dateOf(clock.instant());
        UUID id = tickets.resubmitSolutionFormTicket(
                        submission.issueKey(),
                        submission.writerId(),
                        blankToNull(sections.symptoms()),
                        sections.rootCause(),
                        sections.resolutionSteps(),
                        blankToNull(sections.workaround()),
                        blankToNull(sections.scopeOfApplicability()),
                        submission.solutionScope().name(),
                        today,
                        calendar.weekdays())
                .orElseThrow(TicketNotResubmittableException::new);
        drafts.deleteDraft(submission.writerId(), submission.projectId(), submission.issueKey());
        recordSubmitted(submission, id, true);
        String title = tickets.findById(id).map(Ticket::getTitle).orElse(submission.issueKey());
        notifier.waitingReview(submission.projectId(), id, submission.issueKey(), title);
        return new SubmittedSolutionTicket(id, submission.issueKey(), TicketStatus.PENDING_REVIEW);
    }

    // The writer acts in Jira, without a T-Solve session, so the entry names them (AC-004.22).
    private void recordSubmitted(SolutionFormSubmission submission, UUID ticketId, boolean resubmission) {
        audit.recordFor(
                submission.writerId(),
                submission.writerEmail(),
                AuditAction.SOLUTION_SUBMITTED,
                "TICKET",
                ticketId,
                Map.of("issueKey", submission.issueKey(), "resubmission", resubmission));
    }

    // Only Root cause and Resolution steps are required, in the order of the form (AC-002.3, KAN-474).
    private static void requireSections(SolutionSections sections) {
        required(sections.rootCause(), "Root cause", "rootCause");
        required(sections.resolutionSteps(), "Resolution steps", "resolutionSteps");
        if (sections.length() > MAX_SOLUTION_LENGTH) {
            throw new SolutionTooLongException(MAX_SOLUTION_LENGTH);
        }
    }

    private static String blankToNull(String text) {
        return text.isBlank() ? null : text;
    }

    private static void required(String text, String fieldName, String field) {
        if (text.isBlank()) {
            throw new SolutionSectionRequiredException(fieldName, field);
        }
    }

    // An issue without a summary still gets a title; a long one is cut to the column.
    private static String title(String summary, String issueKey) {
        String title = summary == null || summary.isBlank() ? issueKey : summary.strip();
        if (title.codePointCount(0, title.length()) <= MAX_TITLE_LENGTH) {
            return title;
        }
        return title.substring(0, title.offsetByCodePoints(0, MAX_TITLE_LENGTH));
    }

    // No row inserted: either the Ticket ID exists already, or the Project stopped being ACTIVE meanwhile.
    private RuntimeException notCreated(String issueKey) {
        return tickets.findStatusByTicketId(issueKey).isPresent()
                ? new TicketAlreadyExistsException(issueKey)
                : new ProjectNotActiveException();
    }
}
