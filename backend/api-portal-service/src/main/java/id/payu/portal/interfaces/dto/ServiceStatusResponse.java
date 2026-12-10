package id.payu.portal.interfaces.dto;

import java.util.List;

/**
 * Public-safe status snapshot (Fase 5C). Contains ONLY service name, status
 * and timestamps — never internal URLs, hosts, secrets or exception detail.
 * v1 reports current status only (no historical uptime figures).
 */
public record ServiceStatusResponse(
    String generatedAt,
    String disclaimer,
    List<ServiceStatus> services
) {
    public record ServiceStatus(
        String name,
        String status,
        String timestamp
    ) {}
}
