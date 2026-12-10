package id.payu.partner.adapter.persistence.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One row per delivery attempt (Fase 5B). The aggregate counters on
 * WebhookDeliveryEntity remain the retry-scheduling state; this table is the
 * immutable per-attempt history (attempt ke-n, waktu, status, response code).
 */
@Entity
@Table(name = "webhook_attempts",
       indexes = {
           @Index(name = "idx_attempt_delivery", columnList = "delivery_id")
       })
public class WebhookAttemptEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_id", nullable = false)
    private WebhookDeliveryEntity delivery;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "response_code")
    private Integer responseCode;

    @Column(name = "error_message", length = 1024)
    private String errorMessage;

    @Column(name = "attempted_at", nullable = false)
    private LocalDateTime attemptedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public WebhookAttemptEntity() {}

    public WebhookAttemptEntity(WebhookDeliveryEntity delivery, int attemptNumber, String status,
                                Integer responseCode, String errorMessage) {
        this.delivery = delivery;
        this.attemptNumber = attemptNumber;
        this.status = status;
        this.responseCode = responseCode;
        this.errorMessage = errorMessage;
        this.attemptedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public WebhookDeliveryEntity getDelivery() { return delivery; }
    public void setDelivery(WebhookDeliveryEntity delivery) { this.delivery = delivery; }
    public int getAttemptNumber() { return attemptNumber; }
    public void setAttemptNumber(int attemptNumber) { this.attemptNumber = attemptNumber; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getResponseCode() { return responseCode; }
    public void setResponseCode(Integer responseCode) { this.responseCode = responseCode; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public LocalDateTime getAttemptedAt() { return attemptedAt; }
    public void setAttemptedAt(LocalDateTime attemptedAt) { this.attemptedAt = attemptedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
