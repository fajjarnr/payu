package id.payu.account.adapter.client;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Client-credentials service token for account-service → auth-service calls
 * (loop 178, AUTH-CONVERTER-003). Semantics mirror partner-service's
 * WalletSettlementAdapter.platformToken(): volatile cached token with
 * double-checked locking, 30s expiry skew, fail-closed on a token response
 * without access_token. Used only for the saga-compensation delete call;
 * provisioning (public register path) never requires it.
 */
@Component
public class KeycloakServiceTokenProvider {

    private final RestClient keycloakClient;
    private final String clientId;
    private final String clientSecret;
    private volatile ServiceToken serviceToken;

    public KeycloakServiceTokenProvider(
            @Value("${payu.keycloak.server-url:http://localhost:8099}") String serverUrl,
            @Value("${payu.keycloak.realm:payu}") String realm,
            @Value("${payu.keycloak.client-id:payu-backend}") String clientId,
            @Value("${payu.keycloak.client-secret:}") String clientSecret) {
        this.keycloakClient = RestClient.builder()
                .baseUrl(serverUrl + "/realms/" + realm)
                .build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public String bearerToken() {
        ServiceToken cached = serviceToken;
        if (cached != null && cached.expiresAt().isAfter(Instant.now().plusSeconds(30))) {
            return cached.value();
        }
        synchronized (this) {
            cached = serviceToken;
            if (cached != null && cached.expiresAt().isAfter(Instant.now().plusSeconds(30))) {
                return cached.value();
            }
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", clientId);
            form.add("client_secret", clientSecret);

            Map<?, ?> response = keycloakClient.post()
                    .uri("/protocol/openid-connect/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);
            String value = response == null ? null : Objects.toString(response.get("access_token"), null);
            if (value == null || value.isBlank()) {
                throw new IllegalStateException("Keycloak service token response did not contain access_token");
            }
            long expiresIn = response.get("expires_in") instanceof Number number
                    ? number.longValue()
                    : Long.parseLong(Objects.toString(response.get("expires_in"), "300"));
            serviceToken = new ServiceToken(value, Instant.now().plusSeconds(Math.max(1, expiresIn - 30)));
            return value;
        }
    }

    private record ServiceToken(String value, Instant expiresAt) {
    }
}
