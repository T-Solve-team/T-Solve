package vn.tsolve.tracker.dto;

import java.time.Instant;
import java.util.UUID;

public record TimelineEvent(
        TimelineEventType type,
        Instant at,
        ActorType actorType,
        UUID actorAccountId,
        UUID resolverId,
        UUID previousResolverId,
        String reason,
        String text,
        String dedupeKey) {}
