package id.payu.compliance.unit.storage;

import id.payu.compliance.adapter.storage.AuditArchiveS3Adapter;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ADR-0063: archive failures never fail the DB audit write (caller catches);
 * empty bucket = explicit no-op (disabled), object keys carry no PII.
 */
class AuditArchiveS3AdapterTest {

    @Test
    void archivesWithDeterministicKeyAndNoPii() {
        S3Client s3 = mock(S3Client.class);
        when(s3.putObject(any(PutObjectRequest.class), any(software.amazon.awssdk.core.sync.RequestBody.class)))
                .thenReturn(software.amazon.awssdk.services.s3.model.PutObjectResponse.builder().build());
        AuditArchiveS3Adapter a = new AuditArchiveS3Adapter(s3, "payu-audit-worm", "audit/", 0);
        UUID id = UUID.randomUUID();
        a.archive(id, "tenant-a", LocalDateTime.of(2026, 12, 10, 5, 0), "{\"status\":\"PASS\"}");
        org.mockito.ArgumentCaptor<PutObjectRequest> cap = org.mockito.ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(cap.capture(), any(software.amazon.awssdk.core.sync.RequestBody.class));
        assertThat(cap.getValue().key()).contains("tenant-a/2026/12/");
        assertThat(cap.getValue().key()).doesNotContain("merchant");
    }

    @Test
    void providerFailureDoesNotThrowToCaller() {
        S3Client s3 = mock(S3Client.class);
        when(s3.putObject(any(PutObjectRequest.class), any(software.amazon.awssdk.core.sync.RequestBody.class)))
                .thenThrow(new RuntimeException("s3 down"));
        AuditArchiveS3Adapter a = new AuditArchiveS3Adapter(s3, "payu-audit-worm", "audit/", 0);
        assertThatCode(() -> a.archive(UUID.randomUUID(), "t", LocalDateTime.now(), "{}"))
                .doesNotThrowAnyException();
    }

    @Test
    void emptyBucketIsExplicitNoOp() {
        AuditArchiveS3Adapter a = new AuditArchiveS3Adapter(null, "", "audit/", 0);
        assertThat(a.isEnabled()).isFalse();
        assertThatCode(() -> a.archive(UUID.randomUUID(), "t", LocalDateTime.now(), "{}"))
                .doesNotThrowAnyException();
    }
}
