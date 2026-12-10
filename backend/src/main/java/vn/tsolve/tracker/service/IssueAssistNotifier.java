package vn.tsolve.tracker.service;

import java.util.Set;
import java.util.UUID;
import vn.tsolve.tracker.dto.IssueNotice;

public interface IssueAssistNotifier {

    default void handedOver(IssueNotice notice, Set<UUID> recipients, String eventKey) {
        handedOver(notice, recipients, null, eventKey);
    }

    void handedOver(IssueNotice notice, Set<UUID> recipients, String text, String eventKey);

    void actionFailed(IssueNotice notice, Set<UUID> projectManagers, String reasonText, String eventKey);
}
