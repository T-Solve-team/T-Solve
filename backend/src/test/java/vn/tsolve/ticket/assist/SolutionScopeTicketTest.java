package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;

/** AC-011.4: Ticket.widenScope() widens DEPARTMENT to COMPANY and refuses PROJECT with MSG06. */
class SolutionScopeTicketTest {

    private static final UUID PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Test
    void widensDepartmentScopeToCompany_AC_011_4() {
        Ticket ticket = ticket(null);
        assertThat(ticket.getSolutionScope()).isEqualTo(SolutionScope.DEPARTMENT);

        ticket.widenScope();

        assertThat(ticket.getSolutionScope()).isEqualTo(SolutionScope.COMPANY);
    }

    @Test
    void keepsCompanyScopeWhenWidenedAgain_AC_011_4() {
        Ticket ticket = ticket(SolutionScope.COMPANY);

        ticket.widenScope();

        assertThat(ticket.getSolutionScope()).isEqualTo(SolutionScope.COMPANY);
    }

    @Test
    void refusesWideningProjectScopeWithMsg06AndChangesNothing_AC_011_4() {
        Ticket ticket = ticket(SolutionScope.PROJECT);

        assertThatThrownBy(ticket::widenScope)
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");

        assertThat(ticket.getSolutionScope()).isEqualTo(SolutionScope.PROJECT);
    }

    private static Ticket ticket(SolutionScope scope) {
        return Ticket.imported(
                "SCOPE-1",
                PROJECT_ID,
                TicketSource.JIRA_IMPORT,
                1L,
                "Title",
                "Description",
                "Writer",
                null,
                null,
                scope,
                new Ticket.Solution("Symptoms", "Root cause", "Steps", null, "Scope"));
    }
}
