package vn.tsolve.analytics;

import org.springframework.beans.factory.support.StaticListableBeanFactory;
import vn.tsolve.analytics.service.impl.DashboardPorts;
import vn.tsolve.analytics.service.port.AssistSettings;
import vn.tsolve.analytics.service.port.AssistSettingsHistory;
import vn.tsolve.analytics.service.port.TrackerIssueHistory;
import vn.tsolve.analytics.service.port.WorkingHours;
import vn.tsolve.knowledgegap.service.KnowledgeGapTopics;
import vn.tsolve.ticket.service.SolutionUses;

final class DashboardTestPorts {
    private DashboardTestPorts() {}

    static DashboardPorts from(StaticListableBeanFactory beans) {
        return new DashboardPorts(
                beans.getBeanProvider(AssistSettings.class),
                beans.getBeanProvider(AssistSettingsHistory.class),
                beans.getBeanProvider(WorkingHours.class),
                beans.getBeanProvider(KnowledgeGapTopics.class),
                beans.getBeanProvider(SolutionUses.class),
                beans.getBeanProvider(TrackerIssueHistory.class));
    }
}
