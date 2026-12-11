package vn.tsolve.knowledgegap.service;

import vn.tsolve.identity.dto.ProjectHandedOver;

/** Moves open Knowledge gap topics when a Project Manager hands over a Project (STORY-008). */
public interface GapHandoverService {

    void handOver(ProjectHandedOver event);
}
