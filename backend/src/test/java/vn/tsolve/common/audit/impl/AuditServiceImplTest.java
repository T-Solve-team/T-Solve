package vn.tsolve.common.audit.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;

class AuditServiceImplTest {

    private static final TSolveUser USER = new TSolveUser(
            UUID.fromString("00000000-0000-4000-8000-000000000001"), "ada@example.test", "Ada", Set.of(Role.ADMIN));
    private static final UUID TARGET_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AuditServiceImpl service = new AuditServiceImpl(jdbc, new ObjectMapper());

    @BeforeEach
    void setUp() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(USER, null, USER.authorities()));
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        SecurityContextHolder.clearContext();
    }

    @Test
    void recordsWithoutDetails() {
        service.record(AuditAction.APPROVE, "TICKET", TARGET_ID);

        verify(jdbc)
                .update(
                        anyString(),
                        eq(USER.id()),
                        eq(USER.email()),
                        eq("APPROVE"),
                        eq("TICKET"),
                        eq(TARGET_ID),
                        isNull(),
                        any(Timestamp.class));
    }

    @Test
    void recordsTheGivenActorWithoutASession_AC_002_19() {
        SecurityContextHolder.clearContext();

        service.recordFor(
                USER.id(),
                USER.email(),
                AuditAction.SOLUTION_SUBMITTED,
                "TICKET",
                TARGET_ID,
                Map.of("issueKey", "ITSUP-12"));

        verify(jdbc)
                .update(
                        anyString(),
                        eq(USER.id()),
                        eq(USER.email()),
                        eq("SOLUTION_SUBMITTED"),
                        eq("TICKET"),
                        eq(TARGET_ID),
                        eq("{\"issueKey\":\"ITSUP-12\"}"),
                        any(Timestamp.class));
    }

    @Test
    void refusesTheGivenActorOutsideATransaction_AC_002_19_AC_002_2() {
        TransactionSynchronizationManager.setActualTransactionActive(false);

        assertThatThrownBy(() -> service.recordFor(
                        USER.id(), USER.email(), AuditAction.SOLUTION_SUBMITTED, "TICKET", TARGET_ID, Map.of()))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsUnserializableDetails() {
        assertThatThrownBy(() -> service.record(AuditAction.APPROVE, "TICKET", TARGET_ID, Map.of("bad", new Object())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Audit details must be JSON serializable")
                .hasCauseInstanceOf(JsonProcessingException.class);

        verifyNoInteractions(jdbc);
    }
}
