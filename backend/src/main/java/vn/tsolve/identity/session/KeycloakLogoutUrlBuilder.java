package vn.tsolve.identity.session;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import vn.tsolve.identity.signin.SignInProperties;

/**
 * Builds the Keycloak end-session URL for logout (AC-002.1, AC-002.8) or a refused Workspace sign-in (AC-001.84).
 * The hint comes from the session or verified callback token. Both flows return to the request's origin plus
 * {@code /login}.
 */
@Component
public class KeycloakLogoutUrlBuilder {

    private final SignInProperties properties;

    public KeycloakLogoutUrlBuilder(SignInProperties properties) {
        this.properties = properties;
    }

    public URI build(WebSession session, HttpServletRequest request) {
        return build(session.kind(), session.idTokenHint(), request, null);
    }

    /** {@code messageCode} comes back to Login as {@code state}. */
    public URI forRefusedAccount(String idToken, HttpServletRequest request, String messageCode) {
        return build(WebSession.Kind.WORKSPACE, idToken, request, messageCode);
    }

    private URI build(WebSession.Kind kind, String idToken, HttpServletRequest request, String state) {
        boolean operator = kind == WebSession.Kind.OPERATOR;
        Map<String, String> values = new HashMap<>();
        values.put("realm", operator ? "tsolve-ops" : "tsolve");
        values.put("client", operator ? "tsolve-console" : "tsolve-web");
        values.put("redirect", originOf(request) + "/login");
        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(properties.loginOrigin())
                .replacePath("/realms/{realm}/protocol/openid-connect/logout")
                .replaceQuery(null)
                .fragment(null)
                .queryParam("client_id", "{client}");
        if (idToken != null && !idToken.isEmpty()) {
            builder.queryParam("id_token_hint", "{hint}");
            values.put("hint", idToken);
        }
        builder.queryParam("post_logout_redirect_uri", "{redirect}");
        if (state != null) {
            builder.queryParam("state", "{state}");
            values.put("state", state);
        }
        // encode() on the builder percent-encodes each expanded value strictly (&, #, +, space, ...)
        return builder.encode().build(values);
    }

    private static String originOf(HttpServletRequest request) {
        String scheme = request.getScheme();
        int port = request.getServerPort();
        boolean defaultPort =
                ("http".equalsIgnoreCase(scheme) && port == 80) || ("https".equalsIgnoreCase(scheme) && port == 443);
        return scheme + "://" + request.getServerName() + (defaultPort || port <= 0 ? "" : ":" + port);
    }
}
