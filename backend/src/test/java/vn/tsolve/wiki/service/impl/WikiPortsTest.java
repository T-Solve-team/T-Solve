package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.chatbot.source.service.WikiSources.WikiPassage;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.SpaceRef;
import vn.tsolve.triage.dto.WikiSource;
import vn.tsolve.wiki.repository.AccessRepository;

class WikiPortsTest {
    private static final UUID USER_ID = UUID.randomUUID();
    private static final TSolveUser USER = new TSolveUser(USER_ID, "viewer@example.test", "Viewer", Set.of());
    private static final UUID AVAILABLE = UUID.randomUUID();
    private final AccessRepository repository = mock(AccessRepository.class);

    @ParameterizedTest
    // Every query answers a row of its own, so the title tells which one the passage came from.
    @CsvSource({
        "false, true, Routed for the user, 0, 0",
        "false, false, Any type for the user, 1, 0",
        "true, true, Routed company-wide, 0, 0",
        "true, false, Any type company-wide, 0, 1"
    })
    void searchesTheRoutedTypesFirstAndEveryTypeWhenNonePasses(
            boolean companyWide, boolean routedHit, String title, int visibleSearches, int companyWideSearches) {
        float[] vector = new float[1024];
        String text = Arrays.toString(vector);
        UUID document = UUID.randomUUID();
        Set<String> types = Set.of("FAQ", "OTHER");
        var userRouted = passage(document, "Routed for the user", "Passage", 0.9);
        var userAny = passage(document, "Any type for the user", "Passage", 0.9);
        var companyRouted = passage(document, "Routed company-wide", "Passage", 0.9);
        var companyAny = passage(document, "Any type company-wide", "Passage", 0.9);
        lenient()
                .when(repository.nearestVisibleOfTypes(USER_ID, text, 0.7, 2, types))
                .thenReturn(routedHit ? List.of(userRouted) : List.of());
        lenient()
                .when(repository.nearestCompanyWideOfTypes(text, 0.7, 2, types))
                .thenReturn(routedHit ? List.of(companyRouted) : List.of());
        lenient().when(repository.nearestVisible(USER_ID, text, 0.7, 2)).thenReturn(List.of(userAny));
        lenient().when(repository.nearestCompanyWide(text, 0.7, 2)).thenReturn(List.of(companyAny));
        var details = passage(document, title, "Details", 0.8);
        when(repository.nearestPassages(List.of(document), text, 3, 3000)).thenReturn(List.of(userRouted, details));
        var sources = new WikiSourcesImpl(repository);

        var found = companyWide
                ? sources.nearestCompanyWide(vector, 0.7, 2, types)
                : sources.nearest(USER, vector, 0.7, 2, types);

        assertThat(found).containsExactly(new WikiPassage(document, title, "Passage\n\nDetails", 0.9));
        verify(repository, times(visibleSearches)).nearestVisible(any(), any(), anyDouble(), anyInt());
        verify(repository, times(companyWideSearches)).nearestCompanyWide(any(), anyDouble(), anyInt());
    }

    @Test
    void mapsRankedPassagesAndForwardsThresholdAndLimit_AC_001_5() {
        float[] vector = new float[1024];
        vector[0] = 1;
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var rows = List.of(passage(first, "First", "Best passage", 1), passage(second, "Second", "Next passage", 0.8));
        when(repository.nearestVisible(USER_ID, Arrays.toString(vector), 0.7, 2))
                .thenReturn(rows);
        when(repository.nearestPassages(List.of(first, second), Arrays.toString(vector), 3, 3000))
                .thenReturn(List.of(rows.get(1), rows.getFirst()));

        assertThat(new WikiSourcesImpl(repository).nearest(USER, vector, 0.7, 2))
                .containsExactly(
                        new WikiPassage(first, "First", "Best passage", 1),
                        new WikiPassage(second, "Second", "Next passage", 0.8));
        verify(repository).nearestVisible(USER_ID, Arrays.toString(vector), 0.7, 2);
    }

    @Test
    void skipsPassageLookupWhenNoDocumentRanks_AC_001_5() {
        assertThat(new WikiSourcesImpl(repository).nearest(USER, new float[1024], 0.7, 2))
                .isEmpty();
        verify(repository, never()).nearestPassages(anyCollection(), any(), anyInt(), anyInt());
    }

    @Test
    void givesTheChatbotOnlyCompanyWidePassagesForAJiraQuestion_AC_001_12() {
        float[] vector = new float[1024];
        vector[0] = 1;
        UUID document = UUID.randomUUID();
        var row = passage(document, "Runbook", "Restart the service", 0.85);
        when(repository.nearestCompanyWide(Arrays.toString(vector), 0.7, 3)).thenReturn(List.of(row));
        when(repository.nearestPassages(List.of(document), Arrays.toString(vector), 3, 3000))
                .thenReturn(List.of(row));

        assertThat(new WikiSourcesImpl(repository).nearestCompanyWide(vector, 0.7, 3))
                .containsExactly(new WikiPassage(document, "Runbook", "Restart the service", 0.85));
        verify(repository).nearestCompanyWide(Arrays.toString(vector), 0.7, 3);
    }

    @Test
    void mapsCompanyWidePassagesAndForwardsThresholdAndLimit_AC_001_7() {
        float[] vector = new float[1024];
        vector[0] = 1;
        UUID document = UUID.randomUUID();
        var row = passage(document, "Guide", "Passage", 0.9);
        when(repository.nearestCompanyWide(Arrays.toString(vector), 0.7, 1)).thenReturn(List.of(row));

        assertThat(new WikiSourceRetrievalImpl(repository).nearest(vector, 0.7, 1))
                .containsExactly(new WikiSource(document.toString(), "Guide", "Passage", 0.9));
        verify(repository).nearestCompanyWide(Arrays.toString(vector), 0.7, 1);
    }

    @Test
    void mapsPublicSpaceIdsInRepositoryOrder_AC_001_9_AC_001_10() {
        var alpha = mock(AccessRepository.SpaceRow.class);
        var zulu = mock(AccessRepository.SpaceRow.class);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(alpha.getSpaceId()).thenReturn(first);
        when(alpha.getName()).thenReturn("Alpha");
        when(zulu.getSpaceId()).thenReturn(second);
        when(zulu.getName()).thenReturn("Zulu");
        when(repository.findManagedSpaces(USER_ID)).thenReturn(List.of(alpha));
        when(repository.findViewableSpaces(USER_ID)).thenReturn(List.of(alpha, zulu));

        var lookups = new WikiSpaceLookups(repository);
        assertThat(lookups.findManagedSpaces(USER_ID)).containsExactly(new SpaceRef(first, "Alpha"));
        assertThat(lookups.findViewableSpaces(USER_ID))
                .containsExactly(new SpaceRef(first, "Alpha"), new SpaceRef(second, "Zulu"));
    }

    @ParameterizedTest
    @MethodSource("citationSets")
    void reportsExactlyTheUnavailableInputIdsWithoutQueryingForNone_AC_001_6(
            Set<UUID> cited, Set<UUID> expected, int queries) {
        lenient()
                .when(repository.findAvailableSources(eq(USER_ID), anyCollection()))
                .thenReturn(Set.of(AVAILABLE));

        assertThat(new WikiSourcesImpl(repository).unavailable(USER, cited)).isEqualTo(expected);
        verify(repository, times(queries)).findAvailableSources(eq(USER_ID), anyCollection());
    }

    private static Stream<Arguments> citationSets() {
        UUID missing = UUID.randomUUID();
        return Stream.of(
                Arguments.of(Set.of(AVAILABLE, missing), Set.of(missing), 1), Arguments.of(Set.of(), Set.of(), 0));
    }

    @Test
    void dropsMalformedIdsAndPreservesTheGivenAvailableIds_AC_001_8() {
        String available = UUID.randomUUID().toString().toUpperCase(java.util.Locale.ROOT);
        String missing = UUID.randomUUID().toString();
        when(repository.findAvailableSources(eq(USER_ID), anyCollection()))
                .thenReturn(Set.of(UUID.fromString(available)));

        assertThat(new WikiDocumentAccessImpl(repository)
                        .available(USER_ID.toString(), List.of(available, missing, "old-id", "1-1-1-1-1")))
                .containsExactly(available);
    }

    @Test
    void failsClosedForAnInvalidUserOrNoValidDocumentIds_AC_001_8() {
        var access = new WikiDocumentAccessImpl(repository);
        assertThat(access.available("legacy-user", List.of(UUID.randomUUID().toString())))
                .isEmpty();
        assertThat(access.available(USER_ID.toString(), List.of("legacy-id"))).isEmpty();
        assertThat(access.available(USER_ID.toString(), List.of())).isEmpty();
        assertThat(access.available(null, List.of(UUID.randomUUID().toString())))
                .isEmpty();
        verifyNoInteractions(repository);
    }

    private static AccessRepository.PassageRow passage(UUID id, String title, String text, double similarity) {
        var row = mock(AccessRepository.PassageRow.class);
        when(row.getDocumentId()).thenReturn(id);
        when(row.getTitle()).thenReturn(title);
        when(row.getText()).thenReturn(text);
        when(row.getSimilarity()).thenReturn(similarity);
        return row;
    }
}
