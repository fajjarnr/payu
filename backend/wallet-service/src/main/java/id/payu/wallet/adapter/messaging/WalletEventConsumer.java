package id.payu.wallet.adapter.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.security.multitenancy.TenantContext;
import id.payu.wallet.domain.port.in.WalletUseCase;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;

@Slf4j
@Component
public class WalletEventConsumer {

    private final WalletUseCase walletUseCase;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;

    public WalletEventConsumer(WalletUseCase walletUseCase, ObjectMapper objectMapper,
                               PlatformTransactionManager transactionManager) {
        this.walletUseCase = walletUseCase;
        this.objectMapper = objectMapper;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    @KafkaListener(
            topics = "payu.account.user-created.v1",
            groupId = "wallet-service-group",
            // outbox publishes JSON strings; the global JacksonJsonDeserializer
            // cannot read them without type headers (ARCH-TOPIC-003)
            properties = "value.deserializer=org.apache.kafka.common.serialization.StringDeserializer")
    public void consumeUserCreatedEvent(ConsumerRecord<String, String> record) {
        try {
            JsonNode root = objectMapper.readTree(record.value());
            JsonNode data = root.has("data") ? root.get("data") : root;
            Map<String, Object> payload = objectMapper.convertValue(data, Map.class);

            log.info("Received user.created event: {}", payload);
            Object externalId = payload.get("externalId");
            Object userId = payload.get("userId");
            String accountId = externalId != null && !externalId.toString().isBlank()
                    ? externalId.toString()
                    : userId != null ? userId.toString() : null;

            if (accountId == null) {
                log.warn("No account identifier found in user.created payload");
                return;
            }

            // Tenant propagation (GRPC-TENANT-PROPAGATION-001 Defect B):
            // bind the publisher-stamped tenant for wallet creation;
            // absent/SYSTEM values fall back to today's unset behavior.
            Object tenantObj = payload.get("tenantId");
            String tenantId = tenantObj != null ? tenantObj.toString().trim() : null;
            if (tenantId != null && !tenantId.isBlank() && !"SYSTEM".equals(tenantId)) {
                String previous = TenantContext.getTenantId();
                boolean previousExplicit = TenantContext.isExplicitlySet();
                TenantContext.setTenantId(tenantId);
                try {
                    txTemplate.executeWithoutResult(status -> walletUseCase.createWallet(accountId));
                } finally {
                    if (previousExplicit) {
                        TenantContext.setTenantId(previous);
                    } else {
                        TenantContext.clear();
                    }
                }
            } else {
                if ("SYSTEM".equals(tenantId)) {
                    log.warn("Ignoring SYSTEM tenantId in user-created payload for accountId: {}", accountId);
                }
                walletUseCase.createWallet(accountId);
            }
            log.info("Processed user.created event for accountId: {}", accountId);

        } catch (Exception e) {
            log.error("Failed to process user.created event", e);
            throw new IllegalStateException("Invalid user.created event", e);
        }
    }
}
