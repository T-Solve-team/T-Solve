package vn.tsolve.project.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.project.entity.ProjectStatus;

class ProjectDtoTest {
    private static final UUID PROJECT = new UUID(576, 1);

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullListDtos")
    void normalizesNullListToEmptyList(String dto, Supplier<List<?>> listOf) {
        assertThat(listOf.get()).isEmpty();
    }

    private static Stream<Arguments> nullListDtos() {
        return Stream.of(
                Arguments.of("SiteProjectList", (Supplier<List<?>>)
                        () -> new SiteProjectList(null, MembersSource.JIRA).projects()),
                Arguments.of("SiteProjectRow", (Supplier<List<?>>) () -> new SiteProjectRow(
                                "OPS", null, null, SiteProjectRow.State.ACTIVE, false, PROJECT, null, null, null)
                        .projectManagers()),
                Arguments.of("ProjectSummaryResponse", (Supplier<List<?>>) () -> new ProjectSummaryResponse(
                                PROJECT,
                                "OPS",
                                null,
                                null,
                                null,
                                ProjectStatus.ACTIVE,
                                ProjectState.ACTIVE,
                                null,
                                MembersSource.JIRA)
                        .projectManagers()),
                Arguments.of("MyProjectRow", (Supplier<List<?>>) () -> new MyProjectRow(
                                PROJECT, "OPS", null, null, 0, ProjectStatus.ACTIVE, ProjectState.ACTIVE, null)
                        .projectManagers()),
                Arguments.of("WaitingReason", (Supplier<List<?>>)
                        () -> new WaitingReason(WaitingReasonCode.NO_PROJECT_MANAGER, null).people()),
                Arguments.of("WaitingReasonResponse", (Supplier<List<?>>)
                        () -> new WaitingReasonResponse(WaitingReasonCode.NO_PROJECT_MANAGER, null).people()));
    }
}
