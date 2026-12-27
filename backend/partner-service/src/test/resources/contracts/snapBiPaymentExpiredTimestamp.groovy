package contracts.partner

import org.springframework.cloud.contract.spec.Contract

Contract.make {
    description "Should reject SNAP-BI payment with expired timestamp (4002508)"
    request {
        method POST()
        url "/v1/partner/payments"
        headers {
            header("Content-Type", "application/json")
            header("Authorization", "Bearer contract-token")
            header("X-EXTERNAL-ID", "ext-001")
            header("X-Idempotency-Key", "11111111-1111-4111-8111-111111111111")
            header("X-TIMESTAMP", "2020-01-01T00:00:00+07:00")
            header("X-SIGNATURE", "fixed-signature-for-contract")
        }
        body("{}")
    }
    response {
        status BAD_REQUEST()
        headers {
            contentType(applicationJson())
        }
        body(
            responseCode: "4002508",
            responseMessage: "Invalid or expired timestamp"
        )
    }
}
