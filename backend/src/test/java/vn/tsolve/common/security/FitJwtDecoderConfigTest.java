package vn.tsolve.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.JWKSet;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import vn.tsolve.common.config.TrackerProperties;

class FitJwtDecoderConfigTest {

    @Test
    void buildsRs256DecoderValidatingAppIdAgainstConfiguredJwks() throws Exception {
        byte[] jwks = new JWKSet(FitTokens.KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/jwks.json", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jwks.length);
            try (var out = exchange.getResponseBody()) {
                out.write(jwks);
            }
        });
        server.start();
        try {
            URI jwksUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/jwks.json");
            JwtDecoder decoder =
                    new FitJwtDecoderConfig().fitJwtDecoder(new TrackerProperties(FitTokens.APP_ID, jwksUri));

            Jwt decoded = decoder.decode(FitTokens.sign(b -> b));
            assertThat(FitValidators.cloudId(decoded)).isEqualTo(FitTokens.CLOUD_ID);
            assertThatThrownBy(() -> decoder.decode(FitTokens.signHs256WithPublicKey()))
                    .isInstanceOf(JwtException.class);
            assertThatThrownBy(() ->
                            decoder.decode(FitTokens.sign(b -> b.audience(List.of("ari:cloud:ecosystem::app/other")))))
                    .isInstanceOf(JwtException.class);
        } finally {
            server.stop(0);
        }
    }
}
