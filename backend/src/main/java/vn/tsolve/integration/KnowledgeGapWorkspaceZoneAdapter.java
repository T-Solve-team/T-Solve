package vn.tsolve.integration;

import java.time.ZoneId;
import org.springframework.stereotype.Component;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;

/** Bridges knowledge-gap's time zone port to the bound Workspace's Working hours (AC-003.6, AC-004.5; design K8). */
@Component
public class KnowledgeGapWorkspaceZoneAdapter implements GapWorkspaceZone {

    private final WorkingHours hours;

    public KnowledgeGapWorkspaceZoneAdapter(WorkingHours hours) {
        this.hours = hours;
    }

    @Override
    public ZoneId zone() {
        return hours.current().timeZone();
    }
}
