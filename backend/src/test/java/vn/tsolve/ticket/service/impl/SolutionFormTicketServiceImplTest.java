package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.support.FixedWorkingHours;
import vn.tsolve.ticket.dto.OpenableSolution;
import vn.tsolve.ticket.dto.SolutionFormSubmission;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.dto.SubmittedSolutionTicket;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.ProjectNotActiveException;
import vn.tsolve.ticket.exception.TicketAlreadyExistsException;
import vn.tsolve.ticket.exception.TicketNotResubmittableException;
import vn.tsolve.ticket.repository.SolutionDraftRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketOpenAccess;

class SolutionFormTicketServiceImplTest {

    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000126");
    private static final UUID WRITER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final String ISSUE = "ITSUP-12";
    private static final String EMAIL = "bao@example.test";
    // 18:00 UTC on 10/11 is already 11/11 in Vietnam: the due date counts from the Vietnam day (GBR-10).
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-10T18:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate VIETNAM_TODAY = LocalDate.of(2026, 11, 11);

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final SolutionDraftRepository drafts = mock(SolutionDraftRepository.class);
    private final SolutionNotifier notifier = mock(SolutionNotifier.class);
    private final TicketOpenAccess openAccess = mock(TicketOpenAccess.class);
    private final AuditService audit = mock(AuditService.class);
    private final SolutionFormTicketServiceImpl service = new SolutionFormTicketServiceImpl(
            tickets, drafts, CLOCK, new ReviewCalendar(FixedWorkingHours.DEFAULT), notifier, openAccess, audit);

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                // stored status, may open, expected needsUpdate (NULL = no Solution)
                "UNPUBLISHED, true, NULL",
                "PUBLISHED, false, NULL",
                "PUBLISHED, true, false",
                "NEEDS_UPDATE, true, true"
            })
    void givesOnlyAUsableSolutionTheAccountMayOpen_AC_015_2_AC_015_4(
            TicketStatus status, boolean mayOpen, Boolean needsUpdate) {
        UUID publicId = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
        Ticket ticket = mock(Ticket.class);
        when(ticket.getStatus()).thenReturn(status);
        when(ticket.getPublicId()).thenReturn(publicId);
        when(ticket.getTitle()).thenReturn("Reset VPN profile");
        when(tickets.findForReviewDetail(publicId)).thenReturn(Optional.of(ticket));
        when(openAccess.mayOpen(WRITER, ticket)).thenReturn(mayOpen);

        assertThat(service.findOpenableSolution(WRITER, publicId))
                .isEqualTo(Optional.ofNullable(needsUpdate)
                        .map(flag -> new OpenableSolution(publicId, "Reset VPN profile", flag)));
    }

    @Test
    void readsThePublishedScopeOfTheIssuesTicket_AC_008_10() {
        when(tickets.findPublishedScopeByTicketId(ISSUE)).thenReturn(Optional.of(SolutionScope.COMPANY));

        assertThat(service.findPublishedScope(ISSUE)).contains(SolutionScope.COMPANY);
    }

    @Test
    void createsAPendingReviewTicketDeletesDraftNotifiesAndAudits_AC_001_1_AC_004_1_AC_004_22_BUG_636() {
        givenInserted();

        SubmittedSolutionTicket ticket = service.submit(submission("VPN drops", full()));

        assertThat(ticket).isEqualTo(new SubmittedSolutionTicket(TICKET, ISSUE, TicketStatus.PENDING_REVIEW));
        verify(tickets)
                .insertSolutionFormTicket(
                        PROJECT,
                        ISSUE,
                        "VPN drops",
                        "Ngo Bao",
                        WRITER,
                        "Drops hourly",
                        "Old client",
                        "Update to 5.2",
                        null,
                        "Windows laptops",
                        "PROJECT",
                        VIETNAM_TODAY,
                        "1,2,3,4,5");
        verify(drafts).deleteDraft(WRITER, PROJECT, ISSUE);
        verify(notifier).waitingReview(PROJECT, TICKET, ISSUE, "VPN drops");
        verifyRecorded(false);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   "})
    void fallsBackToIssueKeyWhenSummaryIsNullOrBlank_AC_004_1(String summary) {
        givenInserted();

        service.submit(submission(summary, full()));

        verify(tickets)
                .insertSolutionFormTicket(
                        eq(PROJECT),
                        eq(ISSUE),
                        eq(ISSUE),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any());
        verify(notifier).waitingReview(PROJECT, TICKET, ISSUE, ISSUE);
    }

    @Test
    void cutsALongSummaryToTheTitleColumn_AC_004_1() {
        givenInserted();
        String summary = "😀".repeat(250);

        service.submit(submission(summary, full()));

        verify(tickets)
                .insertSolutionFormTicket(
                        any(),
                        any(),
                        eq("😀".repeat(200)),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any());
    }

    @ParameterizedTest
    @MethodSource("missingRequiredSections")
    void refusesAnEmptyRequiredSectionWithMsg01_AC_002_5_AC_005_5(
            SolutionSections sections, String field, String fieldName) {
        assertThatThrownBy(() -> service.submit(submission("VPN", sections)))
                .isInstanceOfSatisfying(CodedException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG01");
                    assertThat(e.getField()).isEqualTo(field);
                    assertThat(e.getParams()).containsEntry("field_name", fieldName);
                });
        verifyNoInteractions(tickets, drafts, notifier, audit);
    }

    static Stream<Arguments> missingRequiredSections() {
        return Stream.of(
                Arguments.of(
                        new SolutionSections("Drops hourly", "  ", "Update", "", "Laptops"), "rootCause", "Root cause"),
                Arguments.of(new SolutionSections(null, "", " ", null, ""), "rootCause", "Root cause"),
                Arguments.of(
                        new SolutionSections("Drops", "Cause", "   ", "", ""), "resolutionSteps", "Resolution steps"));
    }

    @Test
    void savesEmptySymptomsAndScopeAsNull_AC_002_3() {
        givenInserted();

        service.submit(submission("VPN drops", new SolutionSections(" ", "Old client", "Update to 5.2", "", "")));

        verify(tickets)
                .insertSolutionFormTicket(
                        PROJECT,
                        ISSUE,
                        "VPN drops",
                        "Ngo Bao",
                        WRITER,
                        null,
                        "Old client",
                        "Update to 5.2",
                        null,
                        null,
                        "PROJECT",
                        VIETNAM_TODAY,
                        "1,2,3,4,5");
    }

    @Test
    void acceptsExactlyTenThousandCodePointsAndRefusesOneMoreWithMsg02_AC_002_5() {
        givenInserted();
        String emoji = "😀";
        SolutionSections atLimit = new SolutionSections(emoji.repeat(9_997), "a", "b", "", "c");
        SolutionSections overLimit = new SolutionSections(emoji.repeat(9_998), "a", "b", "", "c");

        service.submit(submission("VPN", atLimit));

        assertThatThrownBy(() -> service.submit(submission("VPN", overLimit)))
                .isInstanceOfSatisfying(
                        CodedException.class, e -> assertThat(e.getCode()).isEqualTo("MSG02"));
    }

    @ParameterizedTest
    @MethodSource("uninsertedSubmissions")
    void refusesUninsertedSubmissionWithoutDeletingDraftOrNotifying_AC_001_1_AC_004_1_AC_004_3(
            Optional<TicketStatus> existingStatus, Class<? extends RuntimeException> expectedType) {
        givenNothingInserted();
        given(tickets.findStatusByTicketId(ISSUE)).willReturn(existingStatus);

        assertThatThrownBy(() -> service.submit(submission("VPN", full()))).isInstanceOf(expectedType);
        verify(drafts, never()).deleteDraft(any(), any(), any());
        verifyNoInteractions(notifier, audit);
    }

    static Stream<Arguments> uninsertedSubmissions() {
        return Stream.of(
                Arguments.of(Optional.of(TicketStatus.PENDING_REVIEW), TicketAlreadyExistsException.class),
                Arguments.of(Optional.empty(), ProjectNotActiveException.class));
    }

    @Test
    void readsTheStatusOfTheIssuesTicket_AC_008_2() {
        given(tickets.findStatusByTicketId(ISSUE)).willReturn(Optional.of(TicketStatus.CHANGES_REQUESTED));

        assertThat(service.findStatus(ISSUE)).contains(TicketStatus.CHANGES_REQUESTED);
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {"NULL,ITSUP-12", "Stored title,Stored title"})
    void resubmitsTheSameTicketDeletesDraftAndNotifiesManagers_AC_001_1_AC_012_4(
            String storedTitle, String expectedTitle) {
        given(tickets.resubmitSolutionFormTicket(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .willReturn(Optional.of(TICKET));
        given(tickets.findById(TICKET))
                .willReturn(Optional.ofNullable(storedTitle).map(SolutionFormTicketServiceImplTest::stored));

        SubmittedSolutionTicket ticket = service.resubmit(submission("VPN drops", full()));

        assertThat(ticket).isEqualTo(new SubmittedSolutionTicket(TICKET, ISSUE, TicketStatus.PENDING_REVIEW));
        verify(tickets)
                .resubmitSolutionFormTicket(
                        ISSUE,
                        WRITER,
                        "Drops hourly",
                        "Old client",
                        "Update to 5.2",
                        null,
                        "Windows laptops",
                        "PROJECT",
                        VIETNAM_TODAY,
                        "1,2,3,4,5");
        verify(drafts).deleteDraft(WRITER, PROJECT, ISSUE);
        verify(notifier).waitingReview(PROJECT, TICKET, ISSUE, expectedTitle);
        verifyRecorded(true);
    }

    @Test
    void refusesAResubmissionThatIsNoLongerInChangesRequestedWithMsg06_AC_012_5_AC_004_23() {
        given(tickets.resubmitSolutionFormTicket(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.resubmit(submission("VPN drops", full())))
                .isInstanceOf(TicketNotResubmittableException.class)
                .satisfies(e -> {
                    TicketNotResubmittableException coded = (TicketNotResubmittableException) e;
                    assertThat(coded.getCode()).isEqualTo("MSG06");
                    assertThat(coded.getStatus().value()).isEqualTo(409);
                });
        verify(drafts, never()).deleteDraft(any(), any(), any());
        verifyNoInteractions(notifier, audit);
    }

    @Test
    void checksTheSectionsOfAResubmissionFirst_AC_012_7() {
        SolutionSections noRootCause = new SolutionSections("Drops", " ", "Update", "", "Laptops");

        assertThatThrownBy(() -> service.resubmit(submission("VPN drops", noRootCause)))
                .isInstanceOf(CodedException.class)
                .satisfies(e -> assertThat(((CodedException) e).getCode()).isEqualTo("MSG01"));
        verifyNoInteractions(tickets, drafts, notifier, audit);
    }

    @Test
    void readsTheSolutionOfTheWritersTicketInChangesRequested_AC_012_2() {
        given(tickets.findResubmittableSections(ISSUE, WRITER)).willReturn(Optional.of(full()));

        assertThat(service.findResubmittable(ISSUE, WRITER)).contains(full());
    }

    // Only a reviewer widens a Solution to the whole company (D52).
    @ParameterizedTest
    @NullSource
    @EnumSource(names = "COMPANY")
    void aSubmissionCarriesOnlyProjectOrDepartment_AC_011_3(SolutionScope refused) {
        assertThatThrownBy(() ->
                        new SolutionFormSubmission(PROJECT, ISSUE, "VPN", WRITER, "Ngo Bao", EMAIL, full(), refused))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Ticket stored(String title) {
        return Ticket.imported(
                ISSUE,
                PROJECT,
                TicketSource.SOLUTION_FORM,
                null,
                title,
                null,
                null,
                null,
                new Ticket.Solution("s", "r", "steps", null, "scope"));
    }

    private void verifyRecorded(boolean resubmission) {
        verify(audit)
                .recordFor(
                        WRITER,
                        EMAIL,
                        AuditAction.SOLUTION_SUBMITTED,
                        "TICKET",
                        TICKET,
                        Map.of("issueKey", ISSUE, "resubmission", resubmission));
    }

    private void givenInserted() {
        given(tickets.insertSolutionFormTicket(
                        any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .willReturn(Optional.of(TICKET));
    }

    private void givenNothingInserted() {
        given(tickets.insertSolutionFormTicket(
                        any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .willReturn(Optional.empty());
    }

    private static SolutionSections full() {
        return new SolutionSections("Drops hourly", "Old client", "Update to 5.2", " ", "Windows laptops");
    }

    private static SolutionFormSubmission submission(String summary, SolutionSections sections) {
        return new SolutionFormSubmission(
                PROJECT, ISSUE, summary, WRITER, "Ngo Bao", EMAIL, sections, SolutionScope.PROJECT);
    }
}
