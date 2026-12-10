package id.payu.dispute.adapter.storage;

import id.payu.dispute.domain.port.out.DisputeEvidenceStoragePort;
import jakarta.annotation.PostConstruct;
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
import java.util.UUID;

/**
 * S3 evidence storage (ADR-0054), following the statement-service pattern:
 * bucket/region/endpoint from env config; empty bucket = fail-closed
 * (isEnabled false, upload throws) instead of silently dropping evidence.
 * The existing metadata-only evidence flow (fileUrl string) is unchanged —
 * callers that already hold bytes use this adapter explicitly.
 */
@Slf4j
@Component
public class DisputeEvidenceS3StorageAdapter implements DisputeEvidenceStoragePort {

    private final S3Client s3Client;
    private final String bucketName;
    private final String keyPrefix;

    @Value("${payu.dispute.evidence.s3.region:ap-southeast-1}")
    private String region;

    @Value("${payu.dispute.evidence.s3.endpoint:}")
    private String endpoint;

    @Value("${payu.dispute.evidence.s3.access-key:}")
    private String accessKey;

    @Value("${payu.dispute.evidence.s3.secret-key:}")
    private String secretKey;

    public DisputeEvidenceS3StorageAdapter(S3Client s3Client, String bucketName, String keyPrefix) {
        this.s3Client = s3Client;
        this.bucketName = bucketName;
        this.keyPrefix = keyPrefix == null ? "disputes/" : keyPrefix;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DisputeEvidenceS3StorageAdapter(
            @Value("${payu.dispute.evidence.s3.bucket:}") String bucketName,
            @Value("${payu.dispute.evidence.s3.region:ap-southeast-1}") String region,
            @Value("${payu.dispute.evidence.s3.endpoint:}") String endpoint,
            @Value("${payu.dispute.evidence.s3.access-key:}") String accessKey,
            @Value("${payu.dispute.evidence.s3.secret-key:}") String secretKey,
            @Value("${payu.dispute.evidence.s3.prefix:disputes/}") String keyPrefix) {
        this.s3Client = buildClient(region, endpoint, accessKey, secretKey, bucketName);
        this.bucketName = bucketName;
        this.keyPrefix = keyPrefix == null ? "disputes/" : keyPrefix;
    }

    private static S3Client buildClient(String region, String endpoint, String accessKey, String secretKey, String bucket) {
        if (bucket == null || bucket.isBlank()) {
            return null;
        }
        var builder = S3Client.builder().region(Region.of(region == null || region.isBlank() ? "ap-southeast-1" : region));
        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
        }
        if (accessKey != null && !accessKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)));
        }
        return builder.build();
    }

    @PostConstruct
    void logStartup() {
        log.info("Dispute evidence S3 storage: enabled={}, bucket={}", isEnabled(), bucketName);
    }

    @Override
    public boolean isEnabled() {
        return s3Client != null && bucketName != null && !bucketName.isBlank();
    }

    @Override
    public String uploadEvidence(UUID disputeId, String fileName, String contentType, byte[] content) {
        if (!isEnabled()) {
            throw new IllegalStateException("Dispute evidence S3 storage not configured (payu.dispute.evidence.s3.bucket empty) — fail-closed");
        }
        String safeName = fileName == null || fileName.isBlank() ? "evidence" : fileName.replaceAll("[^A-Za-z0-9._-]", "_");
        String key = keyPrefix + disputeId + "/" + UUID.randomUUID() + "-" + safeName;
        s3Client.putObject(PutObjectRequest.builder()
                        .bucket(bucketName)
                        .key(key)
                        .contentType(contentType == null ? "application/octet-stream" : contentType)
                        .contentLength((long) content.length)
                        .build(),
                RequestBody.fromBytes(content));
        String path = "s3://" + bucketName + "/" + key;
        log.info("Dispute evidence uploaded: dispute={}, path={}, size={}", disputeId, path, content.length);
        return path;
    }
}
