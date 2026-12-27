package vn.tsolve.tracker.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.tracker.dto.ChangedMyTicketStatus;
import vn.tsolve.tracker.dto.MyTicketFilters;
import vn.tsolve.tracker.dto.MyTicketTransition;
import vn.tsolve.tracker.dto.MyTicketsResponse;

/** The My Tickets screen: the caller's Jira issues, read live, and their status (STORY-024, TR11). */
public interface MyTicketsService {

    MyTicketsResponse list(
            TSolveUser user, boolean includeDone, UUID projectId, List<String> statusIds, String pageToken);

    MyTicketFilters filters(TSolveUser user);

    List<MyTicketTransition> transitions(TSolveUser user, String issueKey);

    ChangedMyTicketStatus changeStatus(TSolveUser user, String issueKey, String transitionId);
}
