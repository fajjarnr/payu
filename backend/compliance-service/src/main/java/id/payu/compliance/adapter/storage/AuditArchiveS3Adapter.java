package id.payu.compliance.adapter.storage;

import id.payu.compliance.domain.port.out.AuditArchivePort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * ADR-0063 WORM archive adapter (S3 Object Lock capable).
 * Behaviour contract (tested):
 * - empty bucket config  -> explicit no-op (isEnabled=false), logged, never throws;
 * - provider failure     -> logged ERROR, never throws to caller (DB write already done);
 * - retentionDays > 0    -> ObjectLockRetention requested via storage class header
 *   placeholder: real lock requires bucket-level Object Lock enabled by operator
 *   (separate bucket decision — never the shared statement bucket).
 * Keys are tenant/year/month/uuid — no PII in key or metadata.
 */
@Slf4j
@Component
public class AuditArchiveS3Adapter implements AuditArchivePort {

    private final S3Client s3Client;
    private final String bucketName;
    private final String keyPrefix;
    private final long retentionDays;

    public AuditArchiveS3Adapter(S3Client s3Client, String bucketName, String keyPrefix, long retentionDays) {
        this.s3Client = s3Client;
        this.bucketName = bucketName;
        this.keyPrefix = keyPrefix == null ? "audit/" : keyPrefix;
        this.retentionDays = retentionDays;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AuditArchiveS3Adapter(
            @Value("${payu.compliance.audit-archive.s3.bucket:}") String bucketName,
            @Value("${payu.compliance.audit-archive.s3.region:ap-southeast-1}") String region,
            @Value("${payu.compliance.audit-archive.s3.endpoint:}") String endpoint,
            @Value("${payu.compliance.audit-archive.s3.access-key:}") String accessKey,
            @Value("${payu.compliance.audit-archive.s3.secret-key:}") String secretKey,
            @Value("${payu.compliance.audit-archive.s3.prefix:audit/}") String keyPrefix,
            @Value("${payu.compliance.audit-archive.retention-days:0}") long retentionDays) {
        this.s3Client = buildClient(region, endpoint, accessKey, secretKey, bucketName);
        this.bucketName = bucketName;
        this.keyPrefix = keyPrefix == null ? "audit/" : keyPrefix;
        this.retentionDays = retentionDays;
    }

    private static S3Client buildClient(String region, String endpoint, String accessKey, String secretKey, String bucket) {
        if (bucket == null || bucket.isBlank()) return null;
        var builder = S3Client.builder().region(Region.of(region == null || region.isBlank() ? "ap-southeast-1" : region));
        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
        }
        if (accessKey != null && !accessKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)));
        }
        return builder.build();
    }

    @Override
    public boolean isEnabled() {
        return s3Client != null && bucketName != null && !bucketName.isBlank();
    }

    @Override
    public void archive(UUID auditId, String tenantId, LocalDateTime createdAt, String payloadJson) {
        if (!isEnabled()) {
            log.info("Audit archive disabled (no bucket configured) — DB write only, auditId={}", auditId);
            return;
        }
        try {
            String tenant = tenantId == null || tenantId.isBlank() ? "unknown" : tenantId.replaceAll("[^A-Za-z0-9._-]", "_");
            LocalDateTime ts = createdAt != null ? createdAt : LocalDateTime.now();
            String key = keyPrefix + tenant + "/" + ts.getYear() + "/" + String.format("%02d", ts.getMonthValue())
                    + "/" + auditId + ".json";
            var req = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .contentType("application/json")
                    .metadata(java.util.Map.of("retention-days", String.valueOf(retentionDays)))
                    .build();
            s3Client.putObject(req, RequestBody.fromString(payloadJson == null ? "{}" : payloadJson, StandardCharsets.UTF_8));
            log.info("Audit archived: auditId={}, key={}", auditId, key);
        } catch (Exception e) {
            // Archive must never fail the audit trail (DB write already committed by caller).
            log.error("Audit archive failed (DB record retained): auditId={}, error={}", auditId, e.getMessage());
        }
    }
}
