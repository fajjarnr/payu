package id.payu.api.common.webhook;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization of {@link WebhookVerifier} (loop 80) — dormant library
 * component (zero consumers outside the webhook package at pin time).
 * Golden vectors were computed independently of the production code
 * (HMAC-SHA256 of {@code timestamp + "." + payload}, hex, secret
 * {@code test-secret}):
 * <ul>
 *   <li>ts 0, payload {@code {"a":1}} ->
 *       sha256=4a67c4a028fbacc788005f2b2e9499358099f6b4c20e3de21727b132b971e000</li>
 *   <li>ts 1700000000000, payload {@code hello} ->
 *       sha256=1ea836ba1a9714e5a5824a9026b2b40567ee9e5e2ddd0d1cb598da3b42afce38</li>
 * </ul>
 * WEBHOOK-COMPUTESIG-NULL-001 fixed (loop 143): computeSignature itself now
 * validates the secret and throws WebhookVerifier.WebhookSecurityException for null/empty,
 * matching the guard verify* already applied.
 */
class WebhookVerifierTest {

    private static final String SECRET = "test-secret";
    private static final String GOLDEN_TS0 =
            "sha256=4a67c4a028fbacc788005f2b2e9499358099f6b4c20e3de21727b132b971e000";
    private static final String GOLDEN_HELLO =
            "sha256=1ea836ba1a9714e5a5824a9026b2b40567ee9e5e2ddd0d1cb598da3b42afce38";

    private WebhookConfig config;
    private WebhookVerifier verifier;

    @BeforeEach
    void setUp() {
        config = new WebhookConfig();
        config.getSecurity().setSecret(SECRET);
        verifier = new WebhookVerifier(config);
    }

    @Test
    void goldenVectorTimestampZeroViaVerifyWithoutTimestamp() {
        assertThat(verifier.computeSignature("{\"a\":1}", 0L, SECRET)).isEqualTo(GOLDEN_TS0);
        assertThat(verifier.verifyWithoutTimestamp("{\"a\":1}", GOLDEN_TS0, SECRET)).isTrue();
    }

    @Test
    void goldenVectorFixedTimestampViaComputeSignatureOnly() {
        assertThat(verifier.computeSignature("hello", 1700000000000L, SECRET))
                .isEqualTo(GOLDEN_HELLO);
    }

    @Test
    void verifyAcceptsFreshTimestampAndRejectsTampering() {
        long now = System.currentTimeMillis();
        String signature = verifier.computeSignature("payload", now, SECRET);

        assertThat(verifier.verify("payload", signature, now, SECRET)).isTrue();
        assertThat(verifier.verify("tampered", signature, now, SECRET)).isFalse();
        assertThat(verifier.verify("payload", signature, now, "wrong-secret")).isFalse();
        // No prefix, prefix-only, and uppercase hex are all mismatches.
        assertThat(verifier.verify("payload", signature.substring("sha256=".length()), now, SECRET))
                .isFalse();
        assertThat(verifier.verify("payload", "sha256=", now, SECRET)).isFalse();
        assertThat(verifier.verify("payload",
                "sha256=" + signature.substring("sha256=".length()).toUpperCase(), now, SECRET))
                .isFalse();
    }

    @Test
    void verifyThreeArgDelegatesToConfiguredSecret() {
        long now = System.currentTimeMillis();
        String signature = verifier.computeSignature("payload", now, SECRET);

        assertThat(verifier.verify("payload", signature, now)).isTrue();
    }

    @Test
    void toleranceMarginsAroundPastWindowAndFutureSkew() {
        long now = System.currentTimeMillis();

        long insidePast = now - 299_000;
        assertThat(verifier.verify("p", verifier.computeSignature("p", insidePast, SECRET),
                insidePast, SECRET)).isTrue();

        long outsidePast = now - 301_000;
        assertThat(verifier.verify("p", verifier.computeSignature("p", outsidePast, SECRET),
                outsidePast, SECRET)).isFalse();

        long insideFuture = now + 4_000;
        assertThat(verifier.verify("p", verifier.computeSignature("p", insideFuture, SECRET),
                insideFuture, SECRET)).isTrue();

        long outsideFuture = now + 6_000;
        assertThat(verifier.verify("p", verifier.computeSignature("p", outsideFuture, SECRET),
                outsideFuture, SECRET)).isFalse();
    }

    @Test
    void configuredToleranceOverridesDeadConstant() {
        config.getSecurity().setToleranceSeconds(60);
        long ts = System.currentTimeMillis() - 120_000;

        // Would pass under the unused 300s constant; fails under configured 60s.
        assertThat(verifier.verify("p", verifier.computeSignature("p", ts, SECRET), ts, SECRET))
                .isFalse();
    }

    @Test
    void computeSignatureRejectsNullAndEmptySecretAsSecurityException() {
        // WEBHOOK-COMPUTESIG-NULL-001 fixed: direct computeSignature calls with
        // a missing secret fail with WebhookSecurityException, not raw NPE/IAE.
        verifier.computeSignature("payload", 0L, "s3cr3t"); // control: valid secret works

        assertThatThrownBy(() -> verifier.computeSignature("payload", 0L, null))
                .isInstanceOf(WebhookVerifier.WebhookSecurityException.class)
                .hasMessageContaining("secret");
        assertThatThrownBy(() -> verifier.computeSignature("payload", 0L, ""))
                .isInstanceOf(WebhookVerifier.WebhookSecurityException.class)
                .hasMessageContaining("secret");
    }

    @Test
    void verifyRejectsNullEmptyMatrix() {
        long now = System.currentTimeMillis();
        String signature = verifier.computeSignature("payload", now, SECRET);

        assertThat(verifier.verify(null, signature, now, SECRET)).isFalse();
        assertThat(verifier.verify("", signature, now, SECRET)).isFalse();
        assertThat(verifier.verify("payload", null, now, SECRET)).isFalse();
        assertThat(verifier.verify("payload", "", now, SECRET)).isFalse();
        assertThat(verifier.verify("payload", signature, now, null)).isFalse();
        assertThat(verifier.verify("payload", signature, now, "")).isFalse();
        assertThat(verifier.verify("payload", signature, 0L, SECRET)).isFalse();
        assertThat(verifier.verify("payload", signature, -1L, SECRET)).isFalse();
    }

    @Test
    void verifyWithoutTimestampRejectsNullEmptyMatrix() {
        assertThat(verifier.verifyWithoutTimestamp(null, GOLDEN_TS0, SECRET)).isFalse();
        assertThat(verifier.verifyWithoutTimestamp("", GOLDEN_TS0, SECRET)).isFalse();
        assertThat(verifier.verifyWithoutTimestamp("{\"a\":1}", null, SECRET)).isFalse();
        assertThat(verifier.verifyWithoutTimestamp("{\"a\":1}", "", SECRET)).isFalse();
        assertThat(verifier.verifyWithoutTimestamp("{\"a\":1}", GOLDEN_TS0, null)).isFalse();
        assertThat(verifier.verifyWithoutTimestamp("{\"a\":1}", GOLDEN_TS0, "")).isFalse();
        assertThat(verifier.verifyWithoutTimestamp("{\"a\":1}", GOLDEN_HELLO, SECRET)).isFalse();
    }
}
