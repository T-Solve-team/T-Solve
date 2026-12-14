package vn.tsolve.analytics.service.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssistSettingsHistory {
    Optional<Instant> firstEnabledAt(UUID projectId);

    List<ThresholdChange> thresholdChanges(UUID projectId, Instant from, Instant to);

    /** A null endpoint is the Workspace default. */
    record ThresholdChange(Instant at, BigDecimal oldValue, BigDecimal newValue) {}
}
