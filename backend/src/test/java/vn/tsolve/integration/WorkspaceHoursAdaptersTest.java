package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;
import org.junit.jupiter.api.Test;
import vn.tsolve.analytics.service.port.WorkingHours.Schedule;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;

class WorkspaceHoursAdaptersTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Set<DayOfWeek> WEEKDAYS = Set.of(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);

    private final WorkingHours hours = mock(WorkingHours.class);
    private final DashboardWorkingHoursAdapter dashboard = new DashboardWorkingHoursAdapter(hours);
    private final KnowledgeGapWorkspaceZoneAdapter knowledgeGap = new KnowledgeGapWorkspaceZoneAdapter(hours);

    @Test
    void dashboardCountsInTheWorkspacesOwnHours_BUG_575_AC_004_2_AC_006_7() {
        given(hours.current())
                .willReturn(new WorkingHoursSettings(LocalTime.of(9, 30), LocalTime.of(18, 0), WEEKDAYS, TOKYO));

        assertThat(dashboard.current())
                .isEqualTo(new Schedule(TOKYO, WEEKDAYS, LocalTime.of(9, 30), LocalTime.of(18, 0)));
    }

    @Test
    void knowledgeGapUsesTheWorkspacesOwnZone_BUG_575_AC_003_6_AC_004_5() {
        given(hours.current())
                .willReturn(new WorkingHoursSettings(LocalTime.of(9, 30), LocalTime.of(18, 0), WEEKDAYS, TOKYO));

        assertThat(knowledgeGap.zone()).isEqualTo(TOKYO);
    }

    @Test
    void neitherHidesAFailedRead_AC_006_7() {
        given(hours.current()).willThrow(new NoTenantException("no Workspace is bound"));

        assertThatThrownBy(dashboard::current).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(knowledgeGap::zone).isInstanceOf(NoTenantException.class);
    }
}
