package id.payu.dispute.adapter.storage;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ADR-0054 evidence storage: S3 port with fail-closed empty-bucket behaviour
 * in prod sense (default bucket only when explicitly configured).
 */
class DisputeEvidenceS3StorageAdapterTest {

    @Test
    void uploadsEvidenceBytesAndReturnsS3Path() {
        S3Client s3 = mock(S3Client.class);
        when(s3.putObject(any(software.amazon.awssdk.services.s3.model.PutObjectRequest.class),
                any(software.amazon.awssdk.core.sync.RequestBody.class)))
                .thenReturn(software.amazon.awssdk.services.s3.model.PutObjectResponse.builder().build());
        DisputeEvidenceS3StorageAdapter a = new DisputeEvidenceS3StorageAdapter(s3, "payu-evidence", "disputes/");
        UUID disputeId = UUID.randomUUID();
        String path = a.uploadEvidence(disputeId, "bukti-transfer.pdf", "application/pdf", new byte[]{1, 2, 3});
        assertThat(path).startsWith("s3://payu-evidence/disputes/" + disputeId + "/");
        verify(s3).putObject(any(software.amazon.awssdk.services.s3.model.PutObjectRequest.class),
                any(software.amazon.awssdk.core.sync.RequestBody.class));
    }

    @Test
    void emptyBucketFailsClosed() {
        DisputeEvidenceS3StorageAdapter a = new DisputeEvidenceS3StorageAdapter(null, "", "disputes/");
        assertThat(a.isEnabled()).isFalse();
        assertThatThrownBy(() -> a.uploadEvidence(UUID.randomUUID(), "x.pdf", "application/pdf", new byte[]{1}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not configured");
    }
}
