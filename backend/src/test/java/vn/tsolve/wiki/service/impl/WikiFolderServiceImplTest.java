package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.wiki.dto.CreateWikiFolderRequest;
import vn.tsolve.wiki.dto.UpdateWikiFolderRequest;
import vn.tsolve.wiki.entity.Folder;
import vn.tsolve.wiki.mapper.WikiFolderMapper;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.FolderRepository;
import vn.tsolve.wiki.repository.WikiDocumentRepository;

class WikiFolderServiceImplTest {
    private static final UUID PARENT = UUID.randomUUID();
    private static final UUID CHILD = UUID.randomUUID();
    private static final UUID UNKNOWN = UUID.randomUUID();

    private final FolderRepository folders = Mockito.mock(FolderRepository.class);
    private final WikiDocumentRepository documents = Mockito.mock(WikiDocumentRepository.class);
    private final AccessRepository access = Mockito.mock(AccessRepository.class);
    private final AuditService audit = Mockito.mock(AuditService.class);
    private final PlatformTransactionManager transactions = Mockito.mock(PlatformTransactionManager.class);
    private final WikiFolderServiceImpl service = new WikiFolderServiceImpl(
            folders, documents, access, audit, Mappers.getMapper(WikiFolderMapper.class), transactions);
    private final UUID user = UUID.randomUUID();
    private final UUID space = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private Folder folder;

    @BeforeEach
    void setup() {
        folder = folder(id, null, "Guides", 1);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(access.findActiveSpace(space)).thenReturn(Optional.of(42L));
        when(access.lockActiveSpace(space)).thenReturn(Optional.of(42L));
        when(access.managesSpace(user, 42)).thenReturn(true);
        when(access.findFolderSpace(id)).thenReturn(Optional.of(space));
        when(folders.findById(id)).thenReturn(Optional.of(folder));
        when(folders.findSubtree(id)).thenReturn(List.of(folder));
        when(folders.saveAndFlush(any())).thenAnswer(call -> {
            Folder saved = call.getArgument(0);
            if (saved.getId() == null) ReflectionTestUtils.setField(saved, "id", id);
            return saved;
        });
    }

    @ParameterizedTest
    @CsvSource({"'\u2003 Guides ', 0, Guides, 1", "Nested, 2, Nested, 3"})
    void createsStrippedFolderUpToLevelThreeWithOneAuditEntry_AC_003_1_AC_003_11(
            String name, int parentLevel, String stored, int level) {
        UUID parent = parentLevel == 0 ? null : PARENT;
        when(folders.findById(PARENT)).thenReturn(Optional.of(folder(PARENT, null, "Parent", parentLevel)));

        var result = service.create(user, space, new CreateWikiFolderRequest(name, parent));

        assertThat(result.folderId()).isEqualTo(id);
        assertThat(result.name()).isEqualTo(stored);
        assertThat(result.parentId()).isEqualTo(parent);
        assertThat(result.level()).isEqualTo(level);
        verify(audit).record(AuditAction.FOLDER_CHANGE, "WIKI_FOLDER", id, details("CREATE", stored, parent));
    }

    @ParameterizedTest
    @CsvSource({"1, 1, 2, true", "2, 0, 1, true", "1, 0, 1, false"})
    void renamesAndMovesWholeSubtreeAndRecordsAudit_AC_003_2_AC_003_11(
            int currentLevel, int destinationLevel, int newLevel, boolean childMoves) {
        folder = folder(id, currentLevel == 1 ? null : UNKNOWN, "Guides", currentLevel);
        Folder child = folder(CHILD, id, "Child", currentLevel + 1);
        UUID parent = destinationLevel == 0 ? null : PARENT;
        when(folders.findById(id)).thenReturn(Optional.of(folder));
        when(folders.findById(PARENT)).thenReturn(Optional.of(folder(PARENT, null, "Destination", destinationLevel)));
        when(folders.findSubtree(id)).thenReturn(List.of(folder, child));

        var result = service.update(user, id, new UpdateWikiFolderRequest(" New name ", parent));

        assertThat(result.name()).isEqualTo("New name");
        assertThat(result.parentId()).isEqualTo(parent);
        assertThat(result.level()).isEqualTo(newLevel);
        assertThat(child.getLevel()).isEqualTo((short) (newLevel + 1));
        assertThat(child.getParentId()).isEqualTo(id);
        assertThat(child.getUpdatedAt().isAfter(Instant.EPOCH)).isEqualTo(childMoves);
        verifyNoInteractions(documents);
        verify(audit).record(AuditAction.FOLDER_CHANGE, "WIKI_FOLDER", id, details("UPDATE", "New name", parent));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mapsOnlySiblingNameConstraintToFieldConflict_AC_003_4_AC_003_12_BUG_261(boolean update) {
        var duplicate = new DataIntegrityViolationException(
                "duplicate", new ConstraintViolationException("duplicate", null, "uq_folder_parent_name"));
        doThrow(duplicate).when(folders).saveAndFlush(any());
        assertThatThrownBy(() -> {
                    if (update) service.update(user, id, new UpdateWikiFolderRequest("guides", null));
                    else service.create(user, space, new CreateWikiFolderRequest("guides", null));
                })
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG85");
                    assertThat(error.getField()).isEqualTo("name");
                });
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @MethodSource("unrelatedFailures")
    void doesNotMislabelUnrelatedDatabaseFailure_AC_003_4_BUG_261(DataIntegrityViolationException failure) {
        doThrow(failure).when(folders).saveAndFlush(any());
        assertThatThrownBy(() -> service.create(user, space, new CreateWikiFolderRequest("Guides", null)))
                .isSameAs(failure);
        verifyNoInteractions(audit);
    }

    private static Stream<DataIntegrityViolationException> unrelatedFailures() {
        return Stream.of(
                new DataIntegrityViolationException("other constraint"),
                new DataIntegrityViolationException(
                        "other", new ConstraintViolationException("other", null, "unrelated_key")));
    }

    @Test
    void rejectsCreatingLevelFour_AC_003_5() {
        when(folders.findById(PARENT)).thenReturn(Optional.of(folder(PARENT, null, "Deep", 3)));
        assertInvalidParent(() -> service.create(user, space, new CreateWikiFolderRequest("New", PARENT)));
        verify(folders, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @MethodSource("invalidTargets")
    void rejectsSelfDescendantAndTooDeepParents_AC_003_5_AC_003_6(UUID target, boolean threeLevels) {
        UUID own = target == null ? id : target;
        Folder child = folder(CHILD, id, "Child", 2);
        Folder grandchild = folder(UUID.randomUUID(), CHILD, "Grandchild", 3);
        when(folders.findSubtree(id))
                .thenReturn(threeLevels ? List.of(folder, child, grandchild) : List.of(folder, child));
        when(folders.findById(PARENT)).thenReturn(Optional.of(folder(PARENT, null, "Destination", 1)));

        assertInvalidParent(() -> service.update(user, id, new UpdateWikiFolderRequest("Guides", own)));

        assertThat(folder.getParentId()).isNull();
        assertThat(grandchild.getLevel()).isEqualTo((short) 3);
        verify(folders, never()).saveAndFlush(any());
    }

    private static Stream<Arguments> invalidTargets() {
        // null stands for the moved folder itself, whose id is per test instance. Its two levels would fit under
        // itself, so only the cycle rule refuses it.
        return Stream.of(Arguments.of(null, false), Arguments.of(CHILD, true), Arguments.of(PARENT, true));
    }

    @ParameterizedTest
    @MethodSource("missingTargets")
    void rejectsUnknownForeignOrInactiveTargets_AC_003_7(
            Consumer<WikiFolderServiceImplTest> arrange, Consumer<WikiFolderServiceImplTest> call) {
        arrange.accept(this);
        assertThatThrownBy(() -> call.accept(this))
                .isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG04"));
        verifyNoInteractions(audit);
    }

    private static Stream<Arguments> missingTargets() {
        Consumer<WikiFolderServiceImplTest> nothing = t -> {};
        Consumer<WikiFolderServiceImplTest> foreignParent = t -> when(t.folders.findById(PARENT))
                .thenReturn(Optional.of(new Folder(99, null, "Other", (short) 1, t.user, Instant.EPOCH)));
        Consumer<WikiFolderServiceImplTest> inactive =
                t -> when(t.access.lockActiveSpace(t.space)).thenReturn(Optional.empty());
        Consumer<WikiFolderServiceImplTest> create =
                t -> t.service.create(t.user, t.space, new CreateWikiFolderRequest("Guides", null));
        Consumer<WikiFolderServiceImplTest> createUnderParent =
                t -> t.service.create(t.user, t.space, new CreateWikiFolderRequest("Guides", PARENT));
        Consumer<WikiFolderServiceImplTest> moveUnderParent =
                t -> t.service.update(t.user, t.id, new UpdateWikiFolderRequest("Guides", PARENT));
        Consumer<WikiFolderServiceImplTest> update =
                t -> t.service.update(t.user, t.id, new UpdateWikiFolderRequest("Guides", null));
        Consumer<WikiFolderServiceImplTest> delete = t -> t.service.delete(t.user, t.id);
        return Stream.of(
                Arguments.of(nothing, createUnderParent),
                Arguments.of(nothing, moveUnderParent),
                Arguments.of(foreignParent, createUnderParent),
                Arguments.of(foreignParent, moveUnderParent),
                Arguments.of(nothing, (Consumer<WikiFolderServiceImplTest>)
                        t -> t.service.update(t.user, UNKNOWN, new UpdateWikiFolderRequest("Guides", null))),
                Arguments.of(nothing, (Consumer<WikiFolderServiceImplTest>) t -> t.service.delete(t.user, UNKNOWN)),
                Arguments.of(inactive, create),
                Arguments.of(inactive, update),
                Arguments.of(inactive, delete));
    }

    @Test
    void deletesEmptyFolderAndAuditsItsPreviousParent_AC_003_8_AC_003_11() {
        service.delete(user, id);
        verify(folders).delete(folder);
        verify(folders).flush();
        verify(audit).record(AuditAction.FOLDER_CHANGE, "WIKI_FOLDER", id, details("DELETE", "Guides", null));
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "2, 1", "1, 0"})
    void refusesNonemptyFolderWithExactDirectCounts_AC_003_9(long children, long held) {
        when(folders.countByParentId(id)).thenReturn(children);
        when(documents.countByFolderId(id)).thenReturn(held);
        assertThatThrownBy(() -> service.delete(user, id))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG87");
                    assertThat(error.getParams())
                            .containsExactlyInAnyOrderEntriesOf(
                                    Map.of("folder_count", children, "document_count", held));
                });
        verify(folders, never()).delete(any());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void rejectsNonmanagerBeforeTakingSpaceLock_AC_003_10_BUG_265(Consumer<WikiFolderServiceImplTest> mutation) {
        when(access.managesSpace(user, 42)).thenReturn(false);
        assertThatThrownBy(() -> mutation.accept(this)).isInstanceOf(AccessDeniedException.class);
        verify(access, never()).lockActiveSpace(any());
        verifyNoInteractions(documents, folders, audit);
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void refusesEveryMutationOfAConfluenceLinkedSpace(Consumer<WikiFolderServiceImplTest> mutation) {
        when(access.isConfluenceLinked(42)).thenReturn(true);
        assertThatThrownBy(() -> mutation.accept(this))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(documents, folders, audit);
    }

    private static Stream<Consumer<WikiFolderServiceImplTest>> mutations() {
        return Stream.of(
                t -> t.service.create(t.user, t.space, new CreateWikiFolderRequest("Guides", null)),
                t -> t.service.update(t.user, t.id, new UpdateWikiFolderRequest("Guides", null)),
                t -> t.service.delete(t.user, t.id));
    }

    @ParameterizedTest
    @ValueSource(strings = {"wiki_document_folder_id_fkey", "folder_parent_id_fkey"})
    void recountsAfterDeleteReferenceConflict_AC_003_9_AC_003_12_BUG_266(String constraint) {
        when(folders.countByParentId(id)).thenReturn(0L, 2L);
        when(documents.countByFolderId(id)).thenReturn(0L, 3L);
        doThrow(new DataIntegrityViolationException(
                        "reference", new ConstraintViolationException("reference", null, constraint)))
                .when(folders)
                .flush();
        assertThatThrownBy(() -> service.delete(user, id))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("MSG87");
                    assertThat(error.getParams())
                            .containsExactlyInAnyOrderEntriesOf(Map.of("folder_count", 2L, "document_count", 3L));
                });
        var order = inOrder(folders, documents, transactions);
        order.verify(folders).countByParentId(id);
        order.verify(documents).countByFolderId(id);
        order.verify(folders).flush();
        order.verify(transactions).rollback(any());
        order.verify(folders).countByParentId(id);
        order.verify(documents).countByFolderId(id);
        verifyNoInteractions(audit);
    }

    @Test
    void preservesUnrelatedDeleteIntegrityFailure_BUG_266() {
        var failure = new DataIntegrityViolationException(
                "other", new ConstraintViolationException("other", null, "unrelated_fkey"));
        doThrow(failure).when(folders).flush();
        assertThatThrownBy(() -> service.delete(user, id)).isSameAs(failure);
        verifyNoInteractions(audit);
    }

    @Test
    void propagatesAuditFailureSoTransactionRollsBack_AC_003_11() {
        doThrow(new IllegalStateException("audit unavailable")).when(audit).record(any(), any(), any(), any());
        assertThatThrownBy(() -> service.create(user, space, new CreateWikiFolderRequest("Guides", null)))
                .isInstanceOf(IllegalStateException.class);
    }

    private Folder folder(UUID folderId, UUID parent, String name, int level) {
        Folder value = new Folder(42, parent, name, (short) level, user, Instant.EPOCH);
        ReflectionTestUtils.setField(value, "id", folderId);
        return value;
    }

    private Map<String, Object> details(String operation, String name, UUID parent) {
        Map<String, Object> values = new HashMap<>();
        values.put("operation", operation);
        values.put("name", name);
        values.put("spaceId", space);
        values.put("parentId", parent);
        return values;
    }

    private void assertInvalidParent(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(MessageCodeException.class, error -> {
            assertThat(error.getCode()).isEqualTo("MSG86");
            assertThat(error.getField()).isEqualTo("parentId");
        });
        verifyNoInteractions(audit);
    }
}
