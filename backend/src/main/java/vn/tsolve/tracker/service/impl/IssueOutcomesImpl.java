package vn.tsolve.tracker.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.tracker.dto.IssueOutcomeView;
import vn.tsolve.tracker.dto.IssueTimelineEntry;
import vn.tsolve.tracker.entity.IssueAssistEvent;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueOutcomes;

@Service
public class IssueOutcomesImpl implements IssueOutcomes {

    private static final String SYSTEM_ACTOR_LABEL = "T-Solve";
    private static final String REPORTER_ACTOR_LABEL = "Reporter";

    private final SuggestionResultRepository suggestionResultRepository;
    private final IssueAssistEventRepository eventRepository;
    private final AccountDirectory accountDirectory;

    public IssueOutcomesImpl(
            SuggestionResultRepository suggestionResultRepository,
            IssueAssistEventRepository eventRepository,
            AccountDirectory accountDirectory) {
        this.suggestionResultRepository = suggestionResultRepository;
        this.eventRepository = eventRepository;
        this.accountDirectory = accountDirectory;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<IssueOutcomeView> of(String issueKey) {
        if (issueKey == null || issueKey.isBlank()) {
            return Optional.empty();
        }
        return suggestionResultRepository.findByJiraIssueKey(issueKey).map(result -> {
            UUID resolverId = result.getResolverId();
            return new IssueOutcomeView(
                    result.getOutcome(),
                    resolverId,
                    accountName(resolverId),
                    result.getDuplicateDecision(),
                    result.getClosedAt());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<IssueTimelineEntry> timeline(String issueKey) {
        if (issueKey == null || issueKey.isBlank()) {
            return List.of();
        }
        Optional<SuggestionResult> result = suggestionResultRepository.findByJiraIssueKey(issueKey);
        if (result.isEmpty()) {
            return List.of();
        }
        List<IssueAssistEvent> events = eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(
                result.get().getId());
        if (events.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names = new HashMap<>();
        return events.stream().map(event -> toEntry(event, names)).toList();
    }

    private IssueTimelineEntry toEntry(IssueAssistEvent event, Map<UUID, String> names) {
        return new IssueTimelineEntry(
                event.getEventType().name(),
                event.getOccurredAt(),
                actorName(event, names),
                event.getReason(),
                cachedAccountName(event.getResolverId(), names),
                cachedAccountName(event.getPreviousResolverId(), names),
                event.getText());
    }

    private String actorName(IssueAssistEvent event, Map<UUID, String> names) {
        return switch (event.getActorType()) {
            case SYSTEM -> SYSTEM_ACTOR_LABEL;
            case REPORTER -> REPORTER_ACTOR_LABEL;
            case ACCOUNT -> cachedAccountName(event.getActorAccountId(), names);
        };
    }

    private String cachedAccountName(UUID accountId, Map<UUID, String> names) {
        if (accountId == null) {
            return null;
        }
        if (!names.containsKey(accountId)) {
            names.put(accountId, accountName(accountId));
        }
        return names.get(accountId);
    }

    private String accountName(UUID accountId) {
        if (accountId == null) {
            return null;
        }
        return accountDirectory
                .findById(accountId)
                .map(DirectoryAccount::fullName)
                .orElse(null);
    }
}
