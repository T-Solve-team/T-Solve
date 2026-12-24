package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.NoneNestedConditions;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;

/**
 * Where tenant routing is off (profile {@code dev}, or no Registry): the Workspaces there have no Registry row, so a
 * claim could not be stored.
 */
@Service
@Conditional(AcceptAllWorkspaceEmailRegistry.RoutingOff.class)
public class AcceptAllWorkspaceEmailRegistry implements WorkspaceEmailRegistry {
    @Override
    public boolean claim(UUID workspaceId, String email) {
        return true;
    }

    /** The exact opposite of the condition of {@link PlatformWorkspaceEmailRegistry}. */
    static class RoutingOff extends NoneNestedConditions {
        RoutingOff() {
            super(ConfigurationPhase.REGISTER_BEAN);
        }

        @ConditionalOnExpression("!'${tsolve.registry.url:}'.isBlank()")
        @Profile("!dev")
        static class RoutingOn {}
    }
}
