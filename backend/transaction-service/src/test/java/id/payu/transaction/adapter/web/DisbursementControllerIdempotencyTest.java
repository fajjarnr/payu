package id.payu.transaction.adapter.web;

import id.payu.commons.idempotency.Idempotent;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Loop 44: the BI-FAST callback must NOT carry @Idempotent. External bank
 * callbacks authenticate by HMAC signature and send no idempotency key;
 * duplicate-callback dedupe is owned by the disbursement state machine
 * (IMP-5: row lock + terminal-state no-op in complete/failDisbursement,
 * pinned by DisbursementServiceTest double-callback cases).
 */
class DisbursementControllerIdempotencyTest {

    @Test
    void callbackMustNotRequireIdempotencyKey() {
        Method method = Arrays.stream(DisbursementController.class.getDeclaredMethods())
                .filter(candidate -> candidate.getName().equals("handleCallback"))
                .findFirst()
                .orElseThrow();
        Idempotent idempotent = method.getAnnotation(Idempotent.class);
        assertNull(idempotent,
                "handleCallback must not require X-Idempotency-Key (external BI-FAST contract; IMP-5 dedupe owns retries)");
    }
}
