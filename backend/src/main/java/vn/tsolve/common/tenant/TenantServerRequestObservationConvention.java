package vn.tsolve.common.tenant;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;

/**
 * Adds the low-cardinality {@code workspace} label to {@code http.server.requests} from the request attribute written
 * by the tenant resolver, because the observation stops after the resolver has unbound the Workspace (D10).
 */
@Component
public class TenantServerRequestObservationConvention extends DefaultServerRequestObservationConvention {

    @Override
    public KeyValues getLowCardinalityKeyValues(ServerRequestObservationContext context) {
        return super.getLowCardinalityKeyValues(context).and(workspaceKeyValue(context));
    }

    private KeyValue workspaceKeyValue(ServerRequestObservationContext context) {
        HttpServletRequest request = context.getCarrier();
        Object attr = request != null ? request.getAttribute(TenantMetrics.REQUEST_ATTRIBUTE) : null;
        String workspace = (attr instanceof String siteName && !siteName.isBlank()) ? siteName : TenantMetrics.NONE;
        return KeyValue.of(TenantMetrics.WORKSPACE_TAG, workspace);
    }
}
