package id.payu.gateway.application.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization of {@link DeeplinkService} (loop 92) via direct
 * instantiation with the secret field set to a test value. Signature
 * recomputation includes the trailing '&' (dataToSign is captured
 * before "sig=" is appended and exp= ends with '&'). Negative expiry
 * is accepted as-is by production (no validation) — pinned bracketed
 * and ticketed DEEPLINK-NEGATIVE-EXPIRY-001.
 */
class DeeplinkServiceTest {

    private static final String SECRET = "test-deeplink-secret";

    private DeeplinkService service;

    @BeforeEach
    void setUp() {
        service = new DeeplinkService();
        service.deeplinkSecret = SECRET;
    }

    private String recomputeSig(String deeplinkUrl) throws Exception {
        int idx = deeplinkUrl.lastIndexOf("&sig=");
        String signed = deeplinkUrl.substring(0, idx + 1); // keep trailing '&'
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(signed.getBytes(StandardCharsets.UTF_8)));
    }

    private String sigOf(String url) {
        return url.substring(url.lastIndexOf("&sig=") + "&sig=".length());
    }

    private void assertBracket(Instant value, Instant before, Instant after, long plusSeconds) {
        assertFalse(value.isBefore(before.plusSeconds(plusSeconds)),
                "value " + value + " before bracket");
        assertFalse(value.isAfter(after.plusSeconds(plusSeconds)),
                "value " + value + " after bracket");
    }

    @Test
    void fullParamsOrderedWithVerifiableSignature() throws Exception {
        Instant before = Instant.now();
        DeeplinkService.DeeplinkResult result = service.generateDeeplink(
                new DeeplinkService.DeeplinkRequest("topup", "tok-1", "50000", "ord-9", "partner-7", 30));
        Instant after = Instant.now();

        assertEquals("topup", result.action());
        String url = result.deeplinkUrl();
        assertTrue(url.startsWith("payu://topup?token=tok-1&amount=50000&orderId=ord-9&partnerId=partner-7&exp="),
                url);
        assertEquals(recomputeSig(url), sigOf(url));
        assertBracket(result.expiresAt(), before, after, 30 * 60);
        assertEquals(result.expiresAt().getEpochSecond(),
                Long.parseLong(url.split("exp=")[1].split("&")[0]));
    }

    @Test
    void universalLinkSharesParamsExpiryAndSignature() {
        DeeplinkService.DeeplinkResult result = service.generateDeeplink(
                new DeeplinkService.DeeplinkRequest("pay", "tok", null, null, null, 15));

        assertTrue(result.universalLink().startsWith("https://app.payu.fajjjar.my.id/pay?"));
        assertTrue(result.universalLink().contains("token=tok&"), result.universalLink());
        assertEquals(sigOf(result.deeplinkUrl()), sigOf(result.universalLink()));
        assertEquals(result.expiresAt().getEpochSecond(),
                Long.parseLong(result.universalLink().split("exp=")[1].split("&")[0]));
        assertEquals(result.universalLink(), result.platforms().get("iosUniversalLink"));
    }

    @Test
    void nullActionAndExpiryDefaultToPayAndSixtyMinutes() {
        Instant before = Instant.now();
        DeeplinkService.DeeplinkResult result = service.generateDeeplink(
                new DeeplinkService.DeeplinkRequest(null, null, null, null, null, null));
        Instant after = Instant.now();

        assertEquals("pay", result.action());
        assertTrue(result.deeplinkUrl().startsWith("payu://pay?exp="), result.deeplinkUrl());
        assertFalse(result.deeplinkUrl().contains("token="));
        assertFalse(result.deeplinkUrl().contains("amount="));
        assertBracket(result.expiresAt(), before, after, 60 * 60);
    }

    @Test
    void valuesAreUrlEncodedWithPlusForSpace() {
        DeeplinkService.DeeplinkResult result = service.generateDeeplink(
                new DeeplinkService.DeeplinkRequest("pay", "a b&c", null, null, null, null));

        assertTrue(result.deeplinkUrl().contains("token=a+b%26c"), result.deeplinkUrl());
    }

    @Test
    void platformsMapExact() {
        DeeplinkService.DeeplinkResult result = service.generateDeeplink(
                new DeeplinkService.DeeplinkRequest("transfer", "t", null, null, null, null));

        assertEquals(Map.of(
                "scheme", "payu://transfer",
                "iosUniversalLink", result.universalLink(),
                "androidIntentUri", "intent://transfer#Intent;scheme=payu;package=id.payu.app;end"),
                result.platforms());
    }

    @Test
    void negativeExpiryAcceptedAsIsBracketed() {
        Instant before = Instant.now();
        DeeplinkService.DeeplinkResult result = service.generateDeeplink(
                new DeeplinkService.DeeplinkRequest("pay", null, null, null, null, -5));
        Instant after = Instant.now();

        // Already-expired link: production performs no validation (ticketed).
        assertBracket(result.expiresAt(), before, after, -5 * 60);
        assertTrue(result.expiresAt().isBefore(Instant.now()));
    }

    @Test
    void nullSecretWrapsAsRuntimeExceptionWithNpeCause() {
        service.deeplinkSecret = null;

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.generateDeeplink(
                        new DeeplinkService.DeeplinkRequest("pay", "t", null, null, null, null)));
        assertEquals("Failed to sign deeplink", ex.getMessage());
        assertEquals(NullPointerException.class, ex.getCause().getClass());
    }

    @Test
    void zeroExpiryExpiresImmediatelyBracketed() {
        Instant before = Instant.now();
        DeeplinkService.DeeplinkResult result = service.generateDeeplink(
                new DeeplinkService.DeeplinkRequest("pay", null, null, null, null, 0));
        Instant after = Instant.now();

        assertBracket(result.expiresAt(), before, after, 0);
    }
}
