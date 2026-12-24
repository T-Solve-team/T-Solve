package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.identity.service.DepartmentNames;

class KnowledgeGapDepartmentNamesAdapterTest {

    private static final UUID ACTIVE_ID = UUID.fromString("55220000-0000-0000-0001-000000000001");
    private static final UUID DELETED_ID = UUID.fromString("55220000-0000-0000-0001-000000000002");
    private static final UUID UNKNOWN_ID = UUID.fromString("55220000-0000-0000-0001-000000000003");

    private final DepartmentNames departmentNames = mock(DepartmentNames.class);
    private final KnowledgeGapDepartmentNamesAdapter adapter = new KnowledgeGapDepartmentNamesAdapter(departmentNames);

    @ParameterizedTest
    @MethodSource("nameCases")
    void delegatesNamesIncludingDeletedDepartmentsAndEmptySet_AC_003_1(
            Set<UUID> requested, Map<UUID, String> expected) {
        when(departmentNames.names(requested)).thenReturn(expected);

        assertThat(adapter.names(requested)).containsExactlyInAnyOrderEntriesOf(expected);
        verify(departmentNames).names(requested);
        verifyNoMoreInteractions(departmentNames);
    }

    private static Stream<Arguments> nameCases() {
        return Stream.of(
                Arguments.of(
                        Set.of(ACTIVE_ID, DELETED_ID, UNKNOWN_ID),
                        Map.of(ACTIVE_ID, "IT Support", DELETED_ID, "Archived Ops")),
                Arguments.of(Set.of(), Map.of()));
    }
}
