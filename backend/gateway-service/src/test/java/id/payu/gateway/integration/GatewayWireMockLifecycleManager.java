package id.payu.gateway.integration;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

import java.util.Map;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

/**
 * Loop 35 (GATEWAY-WIREMOCK-PROFILE-001): single owner of all WireMock servers
 * for the gated gateway ITs. {@code start()} runs before the Quarkus app boots
 * and returns the gateway config overrides pointing every service/simulator
 * URL at the dynamic WireMock ports. Test classes must reference the statics
 * at call time (per-test aliasing in {@code @BeforeEach}); never copy them at
 * class-load time.
 *
 * <p>Activated per-class via {@code @QuarkusTestResource(
 * restrictToAnnotatedClass = true)} so other suites never see these overrides.
 */
public class GatewayWireMockLifecycleManager implements QuarkusTestResourceLifecycleManager {

    public static WireMockServer ACCOUNT;
    public static WireMockServer AUTH;
    public static WireMockServer TRANSACTION;
    public static WireMockServer WALLET;
    public static WireMockServer BI_FAST;
    public static WireMockServer DUKCAPIL;
    public static WireMockServer QRIS;

    private static WireMockServer startServer(WireMockServer existing) {
        if (existing != null && existing.isRunning()) {
            return existing;
        }
        WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        return server;
    }

    @Override
    public synchronized Map<String, String> start() {
        ACCOUNT = startServer(ACCOUNT);
        AUTH = startServer(AUTH);
        TRANSACTION = startServer(TRANSACTION);
        WALLET = startServer(WALLET);
        BI_FAST = startServer(BI_FAST);
        DUKCAPIL = startServer(DUKCAPIL);
        QRIS = startServer(QRIS);
        return Map.of(
                "gateway.services.account-service.url", ACCOUNT.baseUrl(),
                "gateway.services.auth-service.url", AUTH.baseUrl(),
                "gateway.services.transaction-service.url", TRANSACTION.baseUrl(),
                "gateway.services.wallet-service.url", WALLET.baseUrl(),
                "gateway.simulators.bi-fast.url", BI_FAST.baseUrl(),
                "gateway.simulators.dukcapil.url", DUKCAPIL.baseUrl(),
                "gateway.simulators.qris.url", QRIS.baseUrl(),
                // Short simulator timeout so the timeout test stays fast; the
                // stub delay (5s) still exceeds it. Prod default stays 30s.
                "gateway.simulators.bi-fast.timeout", "2s");
    }

    @Override
    public void stop() {
        stopAll();
    }

    private static synchronized void stopAll() {
        for (WireMockServer server : new WireMockServer[]{ACCOUNT, AUTH, TRANSACTION, WALLET, BI_FAST, DUKCAPIL, QRIS}) {
            if (server != null) {
                server.stop();
            }
        }
        ACCOUNT = null;
        AUTH = null;
        TRANSACTION = null;
        WALLET = null;
        BI_FAST = null;
        DUKCAPIL = null;
        QRIS = null;
    }
}
