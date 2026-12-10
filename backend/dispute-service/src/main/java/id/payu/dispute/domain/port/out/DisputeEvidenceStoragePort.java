package id.payu.dispute.domain.port.out;

import java.util.UUID;

/**
 * ADR-0054 dispute evidence storage seam. Implementations store evidence bytes
 * and return a durable path/URI persisted on DisputeEvidence.fileUrl.
 */
public interface DisputeEvidenceStoragePort {

    String uploadEvidence(UUID disputeId, String fileName, String contentType, byte[] content);

    boolean isEnabled();
}
