package vn.tsolve.knowledgegap.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.GapScope;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.RenameKnowledgeGapRequest;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.event.KnowledgeGapAssignedEvent;
import vn.tsolve.knowledgegap.exception.KnowledgeGapClosedException;
import vn.tsolve.knowledgegap.exception.KnowledgeGapNotFoundException;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.KnowledgeGapCommandService;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

@Service
public class KnowledgeGapCommandServiceImpl implements KnowledgeGapCommandService {

    private final KnowledgeGapTopicRepository topics;
    private final GapScopeResolver scopeResolver;
    private final GapPorts gapPorts;
    private final KnowledgeGapQueryService queryService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public KnowledgeGapCommandServiceImpl(
            KnowledgeGapTopicRepository topics,
            GapScopeResolver scopeResolver,
            GapPorts gapPorts,
            KnowledgeGapQueryService queryService,
            ApplicationEventPublisher events,
            ObjectProvider<Clock> clock) {
        this.topics = topics;
        this.scopeResolver = scopeResolver;
        this.gapPorts = gapPorts;
        this.queryService = queryService;
        this.events = events;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    @Override
    @Transactional
    public KnowledgeGapDetailResponse assign(TSolveUser user, String gapId, AssignKnowledgeGapRequest request) {
        Objects.requireNonNull(user, "user");
        validateAssignRequest(request);

        UUID id = KnowledgeGapQueryServiceImpl.parseGapId(gapId);
        GapScope scope = scopeResolver.resolve(user);
        KnowledgeGapTopic topic = topics.findByIdForUpdate(id).orElseThrow(KnowledgeGapNotFoundException::new);

        if (!scope.canSee(topic.getDepartmentId(), topic.getAssigneeId())) {
            throw new KnowledgeGapNotFoundException();
        }
        if (!scope.canManage(topic.getDepartmentId())) {
            throw new AccessDeniedException("MSG08");
        }
        if (topic.getStatus() == GapStatus.CLOSED) {
            throw new KnowledgeGapClosedException();
        }

        Instant now = Instant.now(clock);
        LocalDate today = now.atZone(gapPorts.workspaceZone()).toLocalDate();
        if (request.dueDate().isBefore(today)) {
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG_NEW_KG_1", Map.of(), "dueDate");
        }
        if (!gapPorts.isEligibleAssignee(request.assigneeId())) {
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), null);
        }

        UUID previousAssigneeId = topic.getAssigneeId();
        topic.assign(request.assigneeId(), request.dueDate(), scope.accountId(), now);
        topics.save(topic);

        KnowledgeGapDetailResponse detail = queryService.detail(user, id.toString());
        if (!Objects.equals(previousAssigneeId, request.assigneeId())) {
            String departmentName =
                    detail.department() != null && !detail.department().name().isBlank()
                            ? detail.department().name()
                            : null;
            events.publishEvent(new KnowledgeGapAssignedEvent(
                    topic.getId(),
                    request.assigneeId(),
                    topic.getTitle(),
                    departmentName,
                    request.dueDate(),
                    "assign:" + now));
        }
        return detail;
    }

    @Override
    @Transactional
    public KnowledgeGapDetailResponse rename(TSolveUser user, String gapId, RenameKnowledgeGapRequest request) {
        Objects.requireNonNull(user, "user");
        String title = validateRenameRequest(request);

        UUID id = KnowledgeGapQueryServiceImpl.parseGapId(gapId);
        GapScope scope = scopeResolver.resolve(user);
        KnowledgeGapTopic topic = topics.findByIdForUpdate(id).orElseThrow(KnowledgeGapNotFoundException::new);

        if (!scope.canSee(topic.getDepartmentId(), topic.getAssigneeId())) {
            throw new KnowledgeGapNotFoundException();
        }
        if (!scope.canManage(topic.getDepartmentId())) {
            throw new AccessDeniedException("MSG08");
        }

        topic.rename(title);
        topics.save(topic);

        return queryService.detail(user, id.toString());
    }

    @Override
    @Transactional
    public KnowledgeGapDetailResponse close(TSolveUser user, String gapId, CloseKnowledgeGapRequest request) {
        Objects.requireNonNull(user, "user");
        validateCloseRequest(request);

        UUID id = KnowledgeGapQueryServiceImpl.parseGapId(gapId);
        GapScope scope = scopeResolver.resolve(user);
        KnowledgeGapTopic topic = topics.findByIdForUpdate(id).orElseThrow(KnowledgeGapNotFoundException::new);

        if (!scope.canSee(topic.getDepartmentId(), topic.getAssigneeId())) {
            throw new KnowledgeGapNotFoundException();
        }
        if (!scope.canClose(topic.getDepartmentId(), topic.getAssigneeId())) {
            throw new AccessDeniedException("MSG08");
        }
        if (topic.getStatus() == GapStatus.CLOSED) {
            throw new KnowledgeGapClosedException();
        }

        String linkTitle = resolveLinkTitle(scope.accountId(), request.linkType(), request.linkId());

        Instant now = Instant.now(clock);
        topic.close(request.linkType(), request.linkId(), linkTitle, scope.accountId(), now);
        topics.save(topic);

        return queryService.detail(user, id.toString());
    }

    private String resolveLinkTitle(UUID callerAccountId, GapLinkType linkType, UUID linkId) {
        Optional<String> title =
                switch (linkType) {
                    case SOLUTION -> gapPorts.solution(callerAccountId, linkId);
                    case WIKI_PAGE -> gapPorts.wikiPage(callerAccountId, linkId);
                };
        return title.orElseThrow(
                () -> new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG_NEW_KG_3", Map.of(), "linkId"));
    }

    private static String validateRenameRequest(RenameKnowledgeGapRequest request) {
        String raw = request == null ? null : request.title();
        if (raw == null || raw.isBlank()) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "title"), "title");
        }
        String trimmed = raw.strip();
        if (trimmed.codePointCount(0, trimmed.length()) > KnowledgeGapTopic.MAX_TITLE_LENGTH) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST,
                    "MSG02",
                    Map.of("field_name", "title", "max_length", KnowledgeGapTopic.MAX_TITLE_LENGTH),
                    "title");
        }
        return trimmed;
    }

    private static void validateCloseRequest(CloseKnowledgeGapRequest request) {
        GapLinkType linkType = request == null ? null : request.linkType();
        UUID linkId = request == null ? null : request.linkId();
        if (linkType == null && linkId == null) {
            throw new InvalidFieldsException(List.of(
                    new ProblemDetails.FieldError("linkId", "MSG01", Map.of("field_name", "linkId")),
                    new ProblemDetails.FieldError("linkType", "MSG01", Map.of("field_name", "linkType"))));
        }
        if (linkType == null) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "linkType"), "linkType");
        }
        if (linkId == null) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "linkId"), "linkId");
        }
    }

    private static void validateAssignRequest(AssignKnowledgeGapRequest request) {
        UUID assigneeId = request == null ? null : request.assigneeId();
        LocalDate dueDate = request == null ? null : request.dueDate();
        if (assigneeId == null && dueDate == null) {
            throw new InvalidFieldsException(List.of(
                    new ProblemDetails.FieldError("assigneeId", "MSG01", Map.of("field_name", "assigneeId")),
                    new ProblemDetails.FieldError("dueDate", "MSG01", Map.of("field_name", "dueDate"))));
        }
        if (assigneeId == null) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "assigneeId"), "assigneeId");
        }
        if (dueDate == null) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "dueDate"), "dueDate");
        }
    }
}
