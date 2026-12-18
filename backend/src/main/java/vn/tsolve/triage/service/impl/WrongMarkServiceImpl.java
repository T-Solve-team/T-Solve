package vn.tsolve.triage.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.review.event.SuggestionMarkedWrongEvent;
import vn.tsolve.triage.dto.WrongMarkRequest;
import vn.tsolve.triage.repository.SuggestionWrongMarkRepository;
import vn.tsolve.triage.repository.SuggestionWrongMarkRepository.IssueSuggestion;
import vn.tsolve.triage.service.WrongMarkService;

@Service
public class WrongMarkServiceImpl implements WrongMarkService {

    static final Set<String> REASONS = Set.of("NOT_RELEVANT", "OUTDATED", "INCORRECT", "OTHER");
    static final int MAX_TEXT = 500;

    private final SuggestionWrongMarkRepository marks;
    private final ProjectRoles projectRoles;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;
    private final Clock clock;

    public WrongMarkServiceImpl(
            SuggestionWrongMarkRepository marks,
            ProjectRoles projectRoles,
            ApplicationEventPublisher events,
            ObjectMapper json,
            Clock clock) {
        this.marks = marks;
        this.projectRoles = projectRoles;
        this.events = events;
        this.json = json;
        this.clock = clock;
    }

    // Checks in the order of the design (STORY-008): input, result, Resolver, suggestion, earlier mark.
    @Override
    @Transactional
    public void mark(String user, String issueKey, WrongMarkRequest request) {
        String reason = request.reason();
        String text = request.text();
        if (reason == null || !REASONS.contains(reason)) {
            throw badRequest("MSG01", "reason");
        }
        if ("OTHER".equals(reason) && (text == null || text.isBlank())) {
            throw badRequest("MSG01", "text");
        }
        if (text != null && text.codePointCount(0, text.length()) > MAX_TEXT) {
            throw badRequest("MSG02", "text");
        }

        IssueSuggestion suggestion =
                marks.suggestionOf(issueKey).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        UUID account = accountId(user);
        if (account == null || !projectRoles.isResolver(account, suggestion.projectId())) {
            throw new FieldMessageCodeException(HttpStatus.FORBIDDEN, "MSG08", Map.of(), null);
        }
        // A suggestion without a Ticket source has nothing to mark (AC-005.4: no Ticket, no suggestion).
        List<UUID> tickets = ticketIds(suggestion.sourcesUsed());
        if (suggestion.suggestedSolution() == null || tickets.isEmpty() || marks.markedBy(issueKey, account)) {
            throw new BusinessRuleException("MSG06", Map.of());
        }

        Instant now = clock.instant();
        try {
            for (UUID ticket : tickets) {
                marks.insert(issueKey, ticket, account, reason, text, now);
            }
        } catch (DuplicateKeyException race) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        // ticket-review listens after commit, so a rolled-back mark sends no signal (E17).
        tickets.forEach(ticket -> events.publishEvent(new SuggestionMarkedWrongEvent(ticket)));
    }

    // Ticket ids are the Tickets' public_id; an id that is not one is skipped like any unreadable item (AC-004.4).
    private List<UUID> ticketIds(String sourcesUsed) {
        return SourcesUsed.parse(json, sourcesUsed).ticketIds().stream()
                .map(WrongMarkServiceImpl::uuid)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private static UUID accountId(String user) {
        return user == null ? null : uuid(user);
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException notAUuid) {
            return null;
        }
    }

    private static FieldMessageCodeException badRequest(String code, String field) {
        return new FieldMessageCodeException(HttpStatus.BAD_REQUEST, code, Map.of(), field);
    }
}
