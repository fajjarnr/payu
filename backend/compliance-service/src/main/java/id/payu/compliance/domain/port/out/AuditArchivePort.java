package id.payu.compliance.domain.port.out;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * ADR-0063 WORM archive seam for audit reports. Implementations must never
 * fail the primary DB write: archival is best-effort with explicit logging.
 */
public interface AuditArchivePort {

    void archive(UUID auditId, String tenantId, LocalDateTime createdAt, String payloadJson);

    boolean isEnabled();
}
