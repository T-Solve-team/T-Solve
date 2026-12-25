package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.impl.AuditServiceImpl;
import vn.tsolve.common.security.TSolveUser;

class AuditServiceImplTest {
    private static final UUID TARGET = UUID.randomUUID();
    private static final TSolveUser ACTOR = new TSolveUser(UUID.randomUUID(), "pm@example.test", "Reviewer", Set.of());

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AuditServiceImpl service = new AuditServiceImpl(jdbc, new ObjectMapper());

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        TransactionSynchronizationManager.clear();
    }

    @ParameterizedTest
    @MethodSource("missingContexts")
    void refusesMissingTransactionOrActorBeforeInserting_AC_002_2_AC_002_3(Runnable setup, String expectedMessage) {
        setup.run();
        assertThatThrownBy(() -> service.record(AuditAction.APPROVE, "TICKET", TARGET))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(expectedMessage);
        verifyNoInteractions(jdbc);
    }

    @Test
    void passesActorTargetAndJsonToJdbc_AC_002_1() {
        signIn();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        service.record(AuditAction.IMPORT, "PROJECT", TARGET, Map.of("created", 2));
        var json = ArgumentCaptor.forClass(String.class);
        verify(jdbc)
                .update(
                        any(String.class),
                        eq(ACTOR.id()),
                        eq(ACTOR.email()),
                        eq("IMPORT"),
                        eq("PROJECT"),
                        eq(TARGET),
                        json.capture(),
                        any(Timestamp.class));
        assertThat(json.getValue()).isEqualTo("{\"created\":2}");
    }

    @ParameterizedTest
    @MethodSource("nullRequiredArguments")
    void requiresNonNullTargetAndAction_AC_002_1(AuditAction action, String type, UUID id) {
        signIn();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThatThrownBy(() -> service.record(action, type, id)).isInstanceOf(NullPointerException.class);
        verifyNoInteractions(jdbc);
    }

    private static Stream<Arguments> missingContexts() {
        return Stream.of(
                Arguments.of((Runnable) AuditServiceImplTest::signIn, "Audit recording requires a transaction"),
                Arguments.of(
                        (Runnable) () -> TransactionSynchronizationManager.setActualTransactionActive(true),
                        "Audit recording requires a signed-in user"));
    }

    private static Stream<Arguments> nullRequiredArguments() {
        return Stream.of(
                Arguments.of(null, "TICKET", TARGET),
                Arguments.of(AuditAction.APPROVE, null, TARGET),
                Arguments.of(AuditAction.APPROVE, "TICKET", null));
    }

    private static void signIn() {
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(ACTOR, null, ACTOR.authorities()));
    }
}
