package id.payu.account.adapter.persistence;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * ACCOUNT-BLINDINDEX-REINDEX-001: drains legacy NULL-hash users/profiles in
 * batches, then stops polling until the next restart (one query per pod after
 * drain, not a continuous table scan).
 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "payu.account.blind-index-backfill", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class UserBlindIndexBackfillRunner {

    private final UserBlindIndexBackfillBatch backfillBatch;
    private final AtomicLong migrated = new AtomicLong();
    private final AtomicBoolean drained = new AtomicBoolean();

    @Scheduled(initialDelayString = "${payu.account.blind-index-backfill.initial-delay-ms:10000}",
            fixedDelayString = "${payu.account.blind-index-backfill.fixed-delay-ms:60000}")
    public void runNextBatch() {
        if (drained.get()) {
            return;
        }
        try {
            int count = backfillBatch.migrateNextBatch();
            long total = migrated.addAndGet(count);
            if (count > 0) {
                log.info("Account blind-index backfill progress: batch={}, migratedSinceStart={}", count, total);
            } else {
                log.debug("Account blind-index backfill is current: migratedSinceStart={}", total);
            }
            if (count < UserBlindIndexBackfillBatch.BATCH_SIZE) {
                drained.set(true);
            }
        } catch (RuntimeException exception) {
            log.warn("Account blind-index backfill batch failed; scheduled retry will continue", exception);
        }
    }
}
