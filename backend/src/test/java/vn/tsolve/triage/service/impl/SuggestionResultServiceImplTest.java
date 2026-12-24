package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.triage.dto.HistoryQuery;
import vn.tsolve.triage.dto.ManagedProject;
import vn.tsolve.triage.dto.SuggestionProject;
import vn.tsolve.triage.dto.SuggestionResultDetail;
import vn.tsolve.triage.dto.SuggestionResultSummary;
import vn.tsolve.triage.dto.SuggestionWikiSource;
import vn.tsolve.triage.entity.SuggestionResultRecord;
import vn.tsolve.triage.exception.InvalidHistoryFilterException;
import vn.tsolve.triage.exception.ProjectNotManagedException;
import vn.tsolve.triage.mapper.SuggestionResultMapperImpl;
import vn.tsolve.triage.repository.HistoryFilter;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository;
import vn.tsolve.triage.service.JiraSite;
import vn.tsolve.triage.service.ManagedProjects;
import vn.tsolve.triage.service.WikiDocumentAccess;

@ExtendWith(MockitoExtension.class)
class SuggestionResultServiceImplTest {

    private static final String PM = "pm@example.test";
    private static final ManagedProject ITSUP = new ManagedProject(4L, "00000000-0000-4000-8000-000000000101", "ITSUP");
    private static final ManagedProject ITNET = new ManagedProject(5L, "00000000-0000-4000-8000-000000000102", "ITNET");
    // suggestion_result.project_id holds the Project's public_id (tracker's 019-tracker-suggestion-uuid-keys).
    private static final UUID ITSUP_ID = UUID.fromString(ITSUP.publicId());
    private static final UUID ITNET_ID = UUID.fromString(ITNET.publicId());
    private static final HistoryQuery ALL = new HistoryQuery(null, null, null, null, null, null, null);
    private static final String SOURCES = """
            [{"type": "TICKET", "id": 11, "similarity": 0.91},
             {"type": "TICKET", "id": "12", "similarity": 0.83},
             {"type": "WIKI", "id": "a01", "title": "VPN troubleshooting", "similarity": 0.8},
             {"type": "WIKI", "id": "a02", "title": "Archived network guide", "similarity": 0.7}]
            """;

    @Mock
    private SuggestionResultRecordRepository repository;

    @Mock
    private ManagedProjects managedProjects;

    @Mock
    private JiraSite jiraSite;

    @Mock
    private WikiDocumentAccess wikiDocuments;

    private SuggestionResultServiceImpl service() {
        return new SuggestionResultServiceImpl(
                repository,
                managedProjects,
                jiraSite,
                wikiDocuments,
                new SuggestionResultMapperImpl(),
                new ObjectMapper());
    }

    private static SuggestionResultRecord record(
            UUID projectId, String key, String sources, String solution, String answer) {
        // The entity is read-only (no public constructor), so the test reads it through a subclass.
        return new SuggestionResultRecord() {
            @Override
            public UUID getProjectId() {
                return projectId;
            }

            @Override
            public String getJiraIssueKey() {
                return key;
            }

            @Override
            public String getSourcesUsed() {
                return sources;
            }

            @Override
            public String getSuggestedSolution() {
                return solution;
            }

            @Override
            public String getReporterAnswer() {
                return answer;
            }

            @Override
            public Instant getCreatedAt() {
                return Instant.parse("2026-11-01T10:00:00Z");
            }
        };
    }

    private HistoryFilter searched() {
        ArgumentCaptor<HistoryFilter> filter = ArgumentCaptor.forClass(HistoryFilter.class);
        verify(repository).search(filter.capture(), any(Pageable.class));
        return filter.getValue();
    }

    @ParameterizedTest
    @MethodSource("managedProjectOptions")
    void AC_003_7_returnsManagedProjectsSortedByKey(List<ManagedProject> managed, List<SuggestionProject> expected) {
        given(managedProjects.of(PM)).willReturn(managed);

        assertThat(service().projects(PM)).containsExactlyElementsOf(expected);
        verifyNoInteractions(repository);
    }

    private static Stream<Arguments> managedProjectOptions() {
        return Stream.of(
                Arguments.of(
                        List.of(ITSUP, ITNET),
                        List.of(
                                new SuggestionProject(ITNET.publicId(), "ITNET"),
                                new SuggestionProject(ITSUP.publicId(), "ITSUP"))),
                Arguments.of(List.of(), List.of()));
    }

    @Test
    void readsOnlyTheManagedProjectsNewestFirst_AC_003_1() {
        given(managedProjects.of(PM)).willReturn(List.of(ITSUP, ITNET));
        given(repository.search(any(), any()))
                .willReturn(new PageImpl<>(List.of(record(ITSUP_ID, "ITSUP-1", "[]", null, null))));

        Page<SuggestionResultSummary> page = service().history(PM, ALL);

        assertThat(searched().projectIds()).containsExactlyInAnyOrder(ITSUP_ID, ITNET_ID);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).search(any(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).isEqualTo(SuggestionResultServiceImpl.ORDER);
        assertThat(page.getContent()).singleElement().satisfies(row -> {
            assertThat(row.issueKey()).isEqualTo("ITSUP-1");
            assertThat(row.project().projectId()).isEqualTo(ITSUP.publicId());
            assertThat(row.project().key()).isEqualTo("ITSUP");
        });
    }

    @Test
    void returnsNoRowsWhenTheUserManagesNoProject_AC_003_1() {
        given(managedProjects.of(PM)).willReturn(List.of());

        assertThat(service().history(PM, ALL).getContent()).isEmpty();
        verifyNoInteractions(repository);
    }

    @Test
    void combinesProjectAnswerSortAndVietnamDays_AC_003_2() {
        given(managedProjects.of(PM)).willReturn(List.of(ITSUP, ITNET));
        given(repository.search(any(), any())).willReturn(Page.empty());

        HistoryQuery query =
                new HistoryQuery(ITNET.publicId(), "NONE", "2026-11-01", "2026-11-02", null, null, "createdAt,desc");
        service().history(PM, query);

        ArgumentCaptor<HistoryFilter> filterCaptor = ArgumentCaptor.forClass(HistoryFilter.class);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).search(filterCaptor.capture(), pageableCaptor.capture());
        HistoryFilter filter = filterCaptor.getValue();
        assertThat(filter.projectIds()).containsExactly(ITNET_ID);
        assertThat(filter.answer()).isEqualTo("NONE");
        assertThat(filter.start()).isEqualTo(Instant.parse("2026-10-31T17:00:00Z"));
        assertThat(filter.end()).isEqualTo(Instant.parse("2026-11-02T17:00:00Z"));
        assertThat(pageableCaptor.getValue().getSort()).isEqualTo(SuggestionResultServiceImpl.ORDER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"00000000-0000-4000-8000-000000000102", "forged"})
    void refusesAProjectTheUserDoesNotManage_AC_003_3(String projectId) {
        given(managedProjects.of(PM)).willReturn(List.of(ITSUP));

        assertThatThrownBy(() -> service().history(PM, new HistoryQuery(projectId, null, null, null, null, null, null)))
                .isInstanceOfSatisfying(ProjectNotManagedException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG08"));
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @MethodSource("invalidFilters")
    void rejectsInvalidFiltersWithTheirMessageCode_AC_003_4_BUG_106(HistoryQuery query, String expectedCode) {
        assertThatThrownBy(() -> service().history(PM, query))
                .isInstanceOfSatisfying(InvalidHistoryFilterException.class, e -> assertThat(e.getCode())
                        .isEqualTo(expectedCode));
        verifyNoInteractions(managedProjects, repository);
    }

    private static Stream<Arguments> invalidFilters() {
        return Stream.of(
                Arguments.of(new HistoryQuery(null, "MAYBE", null, null, null, null, null), "MSG06"),
                Arguments.of(new HistoryQuery(null, null, null, null, -1, null, null), "MSG06"),
                Arguments.of(new HistoryQuery(null, null, null, null, null, 0, null), "MSG06"),
                Arguments.of(new HistoryQuery(null, null, null, null, null, 101, null), "MSG06"),
                Arguments.of(new HistoryQuery(null, null, null, null, null, null, "createdAt,asc"), "MSG06"),
                Arguments.of(new HistoryQuery(null, null, "2026-11-01", null, null, null, null), "MSG39"),
                Arguments.of(new HistoryQuery(null, null, null, "2026-11-01", null, null, null), "MSG39"),
                Arguments.of(new HistoryQuery(null, null, "2026-02-30", "2026-03-01", null, null, null), "MSG39"),
                Arguments.of(new HistoryQuery(null, null, "01/11/2026", "2026-11-02", null, null, null), "MSG39"),
                Arguments.of(new HistoryQuery(null, null, "2026-11-02", "2026-11-01", null, null, null), "MSG39"),
                Arguments.of(new HistoryQuery(null, null, "2026-11-01", "+999999999-12-31", null, null, null), "MSG39"),
                Arguments.of(new HistoryQuery(null, null, "+10000-01-01", "+10000-01-02", null, null, null), "MSG39"),
                Arguments.of(new HistoryQuery(null, null, "-0001-01-01", "2026-11-01", null, null, null), "MSG39"));
    }

    @ParameterizedTest
    @MethodSource("historyRows")
    void returnsRowFieldsExcerptAndHttpsJiraLink_AC_003_5_AC_003_6(
            Optional<String> siteUrl,
            String sources,
            String solution,
            String answer,
            String expectedUrl,
            int expectedTickets,
            int expectedWiki,
            String expectedExcerpt) {
        given(managedProjects.of(PM)).willReturn(List.of(ITSUP));
        given(jiraSite.url()).willReturn(siteUrl);
        given(repository.search(any(), any()))
                .willReturn(new PageImpl<>(List.of(record(ITSUP_ID, "ITSUP-1", sources, solution, answer))));

        SuggestionResultSummary row = service().history(PM, ALL).getContent().getFirst();

        assertThat(row.jiraIssueUrl()).isEqualTo(expectedUrl);
        assertThat(row.createdAt()).isEqualTo(Instant.parse("2026-11-01T10:00:00Z"));
        assertThat(row.ticketSourceCount()).isEqualTo(expectedTickets);
        assertThat(row.wikiSourceCount()).isEqualTo(expectedWiki);
        assertThat(row.reporterAnswer()).isEqualTo(answer);
        assertThat(row.suggestedSolutionExcerpt()).isEqualTo(expectedExcerpt);
    }

    private static Stream<Arguments> historyRows() {
        String longSolution = "  Check   the VPN\nconfiguration. " + "x".repeat(300);
        String expectedExcerpt = ("Check the VPN configuration. " + "x".repeat(300)).substring(0, 200);
        return Stream.of(
                Arguments.of(
                        Optional.of("https://acme.atlassian.net/"),
                        SOURCES,
                        longSolution,
                        "YES",
                        "https://acme.atlassian.net/browse/ITSUP-1",
                        2,
                        2,
                        expectedExcerpt),
                Arguments.of(Optional.empty(), "[]", null, null, null, 0, 0, null),
                Arguments.of(Optional.of("http://acme.atlassian.net"), "[]", null, null, null, 0, 0, null));
    }

    @ParameterizedTest
    @MethodSource("detailCases")
    void returnsFullSuggestionAndWikiAvailability_AC_004_1_AC_004_3(
            String solution,
            String answer,
            Optional<String> siteUrl,
            Set<String> availableWiki,
            String expectedUrl,
            List<String> expectedWikiSources) {
        given(managedProjects.of(PM)).willReturn(List.of(ITSUP));
        given(repository.findByJiraIssueKeyAndProjectIdIn(eq("ITSUP-1"), anyCollection()))
                .willReturn(Optional.of(record(ITSUP_ID, "ITSUP-1", SOURCES, solution, answer)));
        given(wikiDocuments.available(eq(PM), anyCollection())).willReturn(availableWiki);
        given(jiraSite.url()).willReturn(siteUrl);

        SuggestionResultDetail detail = service().detail(PM, true, "ITSUP-1");

        assertThat(detail.suggestedSolution()).isEqualTo(solution);
        assertThat(detail.reporterAnswer()).isEqualTo(answer);
        assertThat(detail.ticketSourceCount()).isEqualTo(2);
        assertThat(detail.wikiSourceCount()).isEqualTo(2);
        assertThat(detail.wikiSources())
                .extracting(source -> source.documentId() + ":" + source.title() + ":" + source.isAvailable())
                .containsExactlyElementsOf(expectedWikiSources);
        assertThat(detail.project().key()).isEqualTo("ITSUP");
        assertThat(detail.jiraIssueUrl()).isEqualTo(expectedUrl);
    }

    private static Stream<Arguments> detailCases() {
        return Stream.of(
                Arguments.of(
                        "Check the VPN configuration.",
                        "NO",
                        Optional.of("https://acme.atlassian.net"),
                        Set.of("a01"),
                        "https://acme.atlassian.net/browse/ITSUP-1",
                        List.of("a01:VPN troubleshooting:true", "a02:Archived network guide:false")),
                Arguments.of(
                        null,
                        null,
                        Optional.empty(),
                        Set.of(),
                        null,
                        List.of("a01:VPN troubleshooting:false", "a02:Archived network guide:false")));
    }

    @ParameterizedTest
    @MethodSource("hiddenDetailCases")
    void hidesWhetherAResultExistsFromEveryoneItIsNotFor_AC_004_2(
            boolean projectManager,
            String issueKey,
            Consumer<SuggestionResultServiceImplTest> stub,
            Consumer<SuggestionResultServiceImplTest> verifyAfter) {
        stub.accept(this);

        assertThatThrownBy(() -> service().detail(PM, projectManager, issueKey))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        verifyAfter.accept(this);
    }

    private static Stream<Arguments> hiddenDetailCases() {
        return Stream.of(
                Arguments.of(false, "ITSUP-1", (Consumer<SuggestionResultServiceImplTest>) t -> {}, (Consumer<
                                SuggestionResultServiceImplTest>)
                        t -> verifyNoInteractions(t.managedProjects, t.repository)),
                Arguments.of(
                        true,
                        "ITSUP-1",
                        (Consumer<SuggestionResultServiceImplTest>)
                                t -> given(t.managedProjects.of(PM)).willReturn(List.of()),
                        (Consumer<SuggestionResultServiceImplTest>) t -> verifyNoInteractions(t.repository)),
                Arguments.of(
                        true,
                        "ITNET-9",
                        (Consumer<SuggestionResultServiceImplTest>) t -> {
                            given(t.managedProjects.of(PM)).willReturn(List.of(ITSUP));
                            given(t.repository.findByJiraIssueKeyAndProjectIdIn(anyString(), anyCollection()))
                                    .willReturn(Optional.empty());
                        },
                        (Consumer<SuggestionResultServiceImplTest>) t ->
                                verify(t.repository).findByJiraIssueKeyAndProjectIdIn("ITNET-9", Set.of(ITSUP_ID))));
    }

    @ParameterizedTest
    @MethodSource("messySources")
    void skipsSourceItemsItCannotRead_AC_004_4(String sources, int expectedTickets, List<String> expectedWikiIds) {
        given(managedProjects.of(PM)).willReturn(List.of(ITSUP));
        given(repository.findByJiraIssueKeyAndProjectIdIn(anyString(), anyCollection()))
                .willReturn(Optional.of(record(ITSUP_ID, "ITSUP-1", sources, null, null)));

        SuggestionResultDetail detail = service().detail(PM, true, "ITSUP-1");

        assertThat(detail.ticketSourceCount()).isEqualTo(expectedTickets);
        assertThat(detail.wikiSources())
                .extracting(SuggestionWikiSource::documentId)
                .containsExactlyElementsOf(expectedWikiIds);
    }

    private static Stream<Arguments> messySources() {
        String messy = """
                [{"type": "TICKET", "id": 1}, {"type": "TICKET"}, {"type": "TICKET", "id": "   "},
                 {"type": "PDF", "id": 2}, {"type": "WIKI", "id": "a01"},
                 {"type": "WIKI", "id": "a02", "title": "   "},
                 {"type": "WIKI", "id": {"x": 1}, "title": "Odd"},
                 "text", {"type": "WIKI", "id": "a03", "title": "Kept"}]
                """;
        return Stream.of(
                Arguments.of(messy, 1, List.of("a03")),
                Arguments.of("{not json", 0, List.of()),
                Arguments.of(null, 0, List.of()),
                Arguments.of("{}", 0, List.of()));
    }
}
