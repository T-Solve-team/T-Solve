package vn.tsolve.search.retrieval.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.dto.SimilarSolution;
import vn.tsolve.ai.dto.SolutionContent;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.ai.service.SimilarSolutions;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.search.embedding.repository.PgVector;
import vn.tsolve.search.retrieval.repository.SolutionRetrievalRepository;
import vn.tsolve.search.retrieval.repository.SolutionRetrievalRepository.SimilarSolutionRow;
import vn.tsolve.search.scope.service.VisibleScope;
import vn.tsolve.search.scope.service.VisibleScope.Scope;

class SearchSimilarSolutionsTest {
    private static final SolutionContent CONTENT = new SolutionContent("Private draft summary", null, null);
    private static final float[] VECTOR = {1, 0};

    private final EmbeddingClient embeddings = mock(EmbeddingClient.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final VisibleScope visibleScope = mock(VisibleScope.class);
    private final SolutionRetrievalRepository repository = mock(SolutionRetrievalRepository.class);
    private final SimilarSolutions service = new SearchSimilarSolutions(embeddings, accounts, visibleScope, repository);
    private final TSolveUser viewer = new TSolveUser(UUID.randomUUID(), "viewer@example.test", "Viewer", Set.of());
    private final Scope scope = new Scope(Set.of(7L), Set.of(), Set.of(12L), Optional.of(viewer.id()));

    @Test
    void returnsEmptyForUnknownAccount_AC_015_2() {
        when(embeddings.embed(List.of(CONTENT.summary()))).thenReturn(List.of(VECTOR));
        when(accounts.findActive(viewer.id())).thenReturn(Optional.empty());

        assertThat(service.closest(viewer.id(), CONTENT)).isEmpty();

        verify(embeddings).embed(List.of(CONTENT.summary()));
        verify(accounts).findActive(viewer.id());
        verifyNoInteractions(visibleScope, repository);
    }

    @Test
    void returnsEmptyWhenQueryFindsNoCandidate_AC_015_2() {
        when(embeddings.embed(List.of(CONTENT.summary()))).thenReturn(List.of(VECTOR));
        when(accounts.findActive(viewer.id())).thenReturn(Optional.of(viewer));
        when(visibleScope.of(viewer)).thenReturn(scope);
        when(repository.closestVisible(PgVector.literal(VECTOR), scope.departmentIds(), scope.memberProjectIds()))
                .thenReturn(Optional.empty());

        assertThat(service.closest(viewer.id(), CONTENT)).isEmpty();

        verify(repository).closestVisible(PgVector.literal(VECTOR), scope.departmentIds(), scope.memberProjectIds());
    }

    @Test
    void returnsEmptyWhenScopeIsEmpty_AC_015_2() {
        when(embeddings.embed(List.of(CONTENT.summary()))).thenReturn(List.of(VECTOR));
        when(accounts.findActive(viewer.id())).thenReturn(Optional.of(viewer));
        when(visibleScope.of(viewer)).thenReturn(Scope.empty());

        assertThat(service.closest(viewer.id(), CONTENT)).isEmpty();

        verifyNoInteractions(repository);
    }

    @Test
    void omitsBlankAndAbsentPartsFromEmbeddingText_AC_015_1() {
        var content = new SolutionContent(
                "Summary", "  ", new SolutionSections(null, "Root cause", "Resolution steps", "\t", "Excluded scope"));
        when(embeddings.embed(any())).thenReturn(List.of(VECTOR));
        when(accounts.findActive(viewer.id())).thenReturn(Optional.empty());

        service.closest(viewer.id(), content);

        verify(embeddings).embed(List.of("Summary\nRoot cause\nResolution steps"));
    }

    @Test
    void propagatesEmbeddingFailureBeforeAnyLookup_AC_015_3() {
        var failure = new AiUnavailableException();
        when(embeddings.embed(List.of(CONTENT.summary()))).thenThrow(failure);

        assertThatThrownBy(() -> service.closest(viewer.id(), CONTENT)).isSameAs(failure);

        verifyNoInteractions(accounts, visibleScope, repository);
    }

    @Test
    void rejectsNullArgumentsBeforeEmbedding_AC_015_4() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.closest(null, CONTENT));
        assertThatIllegalArgumentException().isThrownBy(() -> service.closest(viewer.id(), null));

        verifyNoInteractions(embeddings, accounts, visibleScope, repository);
    }

    @Test
    void embedsOutsideTransactionsAndKeepsContentOutOfLogs_AC_015_5() throws NoSuchMethodException {
        var closest = SimilarSolutions.class.getMethod("closest", UUID.class, SolutionContent.class);
        assertThat(new AnnotationTransactionAttributeSource().getTransactionAttribute(closest, service.getClass()))
                .isNull();
        when(embeddings.embed(List.of(CONTENT.summary()))).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            return List.of(VECTOR);
        });
        when(accounts.findActive(viewer.id())).thenReturn(Optional.of(viewer));
        when(visibleScope.of(viewer)).thenReturn(scope);
        String title = "Private solution title";
        UUID solutionId = UUID.randomUUID();
        var row = mock(SimilarSolutionRow.class);
        when(row.getTicketId()).thenReturn(solutionId);
        when(row.getTitle()).thenReturn(title);
        when(row.getSimilarity()).thenReturn(0.8);
        when(repository.closestVisible(PgVector.literal(VECTOR), scope.departmentIds(), scope.memberProjectIds()))
                .thenReturn(Optional.of(row));

        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        root.addAppender(appender);
        try {
            assertThat(service.closest(viewer.id(), CONTENT)).contains(new SimilarSolution(solutionId, title, 0.8));
            assertThat(appender.list)
                    .extracting(ILoggingEvent::getFormattedMessage)
                    .noneMatch(message -> message.contains(CONTENT.summary()) || message.contains(title));
        } finally {
            root.detachAppender(appender);
            appender.stop();
        }
    }
}
