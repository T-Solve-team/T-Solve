package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.service.DepartmentNames;

class KnowledgeGapDepartmentNamesAdapterTest {

    private static final UUID ACTIVE_ID = UUID.fromString("55220000-0000-0000-0001-000000000001");
    private static final UUID DELETED_ID = UUID.fromString("55220000-0000-0000-0001-000000000002");
    private static final UUID UNKNOWN_ID = UUID.fromString("55220000-0000-0000-0001-000000000003");

    private final DepartmentNames departmentNames = mock(DepartmentNames.class);
    private final KnowledgeGapDepartmentNamesAdapter adapter = new KnowledgeGapDepartmentNamesAdapter(departmentNames);

    @Test
    void delegatesNamesIncludingDeletedDepartments_AC_003_1() {
        Set<UUID> requested = Set.of(ACTIVE_ID, DELETED_ID, UNKNOWN_ID);
        Map<UUID, String> expected = Map.of(ACTIVE_ID, "IT Support", DELETED_ID, "Archived Ops");
        when(departmentNames.names(requested)).thenReturn(expected);

        assertThat(adapter.names(requested)).containsExactlyInAnyOrderEntriesOf(expected);
        verify(departmentNames).names(requested);
        verifyNoMoreInteractions(departmentNames);
    }

    @Test
    void answersEmptyForEmptySet_AC_003_1() {
        when(departmentNames.names(Set.of())).thenReturn(Map.of());

        assertThat(adapter.names(Set.of())).isEmpty();
        verify(departmentNames).names(Set.of());
        verifyNoMoreInteractions(departmentNames);
    }
}
