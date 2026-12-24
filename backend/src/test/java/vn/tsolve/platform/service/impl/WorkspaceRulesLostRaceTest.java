package vn.tsolve.platform.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.postgresql.util.PSQLException;
import org.postgresql.util.PSQLState;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DuplicateKeyException;
import vn.tsolve.platform.exception.WorkspaceRuleException;

class WorkspaceRulesLostRaceTest {

    @ParameterizedTest(name = "constraint {0}")
    @MethodSource("knownConstraints")
    void mapsKnownUniqueConstraintViolationsToWorkspaceRuleException_AC_013_19(
            String constraint, String expectedField, String expectedCode, String expectedRule, String expectedMessage) {
        DuplicateKeyException failure = duplicateKeyWithConstraint(constraint);

        Optional<WorkspaceRuleException> refusal = WorkspaceRules.lostRace(failure);

        assertThat(refusal).get().satisfies(exception -> {
            assertThat(exception.getField()).isEqualTo(expectedField);
            assertThat(exception.getCode()).isEqualTo(expectedCode);
            assertThat(exception.getRule()).isEqualTo(expectedRule);
            assertThat(exception.getMessage()).isEqualTo(expectedMessage);
        });
    }

    static Stream<Arguments> knownConstraints() {
        return Stream.of(
                arguments(
                        "uq_tenant_workspace_site_name",
                        "siteName",
                        null,
                        "The site name is taken by another Workspace.",
                        "The site name is taken by another Workspace."),
                arguments(
                        "workspace_email_pkey",
                        "email",
                        "MSG155",
                        "The email belongs to another Workspace (GBR-16).",
                        "MSG155"),
                arguments(
                        "uq_tenant_workspace_google_domain",
                        "googleDomain",
                        "MSG138",
                        "The Google domain belongs to another Workspace.",
                        "MSG138"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unmappedDuplicates")
    void returnsEmptyForNonConstraintOrOtherDuplicateKeyFailures(String label, DuplicateKeyException failure) {
        assertThat(WorkspaceRules.lostRace(failure)).isEmpty();
    }

    static Stream<Arguments> unmappedDuplicates() {
        return Stream.of(
                arguments("non-PSQLException cause", new DuplicateKeyException("dup", new RuntimeException("other"))),
                arguments(
                        "PSQLException without server error message",
                        new DuplicateKeyException("dup", new PSQLException("dup", PSQLState.UNIQUE_VIOLATION))),
                arguments("unknown constraint", duplicateKeyWithConstraint("uq_other_constraint")),
                arguments("null constraint", duplicateKeyWithConstraint(null)));
    }

    private static DuplicateKeyException duplicateKeyWithConstraint(String constraint) {
        ServerErrorMessage error = mock(ServerErrorMessage.class);
        when(error.getConstraint()).thenReturn(constraint);
        PSQLException psql = mock(PSQLException.class);
        when(psql.getServerErrorMessage()).thenReturn(error);
        return new DuplicateKeyException("duplicate key", psql);
    }
}
