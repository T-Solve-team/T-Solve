package vn.tsolve.analytics.service.port;

import java.util.OptionalDouble;
import java.util.UUID;

@FunctionalInterface
public interface AssistSettings {
    OptionalDouble confidenceThreshold(UUID projectId);
}
