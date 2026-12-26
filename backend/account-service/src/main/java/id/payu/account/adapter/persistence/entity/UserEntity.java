package id.payu.account.adapter.persistence.entity;

import id.payu.security.multitenancy.TenantAware;
import id.payu.security.annotation.Sensitive;
import id.payu.security.converter.EncryptedStringConverter;
import id.payu.security.multitenancy.TenantEntityListener;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "users")
@TenantAware
@EntityListeners(TenantEntityListener.class)
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "external_id", unique = true, nullable = false)
    private String externalId; // Keycloak ID or other IAM ID

    // ACCOUNT-TENANT-USERNAME-001: uniqueness is per-tenant via V116
    // composite index (tenant_id, username), not a global column constraint.
    @Column(name = "username", nullable = false)
    @Sensitive
    private String username;

    // ACCOUNT-ENTITY-UNIQUE-DRIFT-001 (loop 27): no unique=true — V6 dropped the
    // global ciphertext-column uniques (random-IV encryption makes them inert);
    // uniqueness lives in V105 composite partial indexes on (tenant_id, *_hash).
    @Column(name = "email", nullable = false, length = 512)
    @Sensitive
    @Convert(converter = EncryptedStringConverter.class)
    private String email;

    @Column(name = "phone_number", length = 512)
    @Sensitive
    @Convert(converter = EncryptedStringConverter.class)
    private String phoneNumber;

    @Column(name = "email_hash", length = 64)
    private String emailHash;

    @Column(name = "phone_number_hash", length = 64)
    private String phoneNumberHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private UserStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "kyc_status", nullable = false)
    private KycStatus kycStatus;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public UserEntity() {
    }

    public UserEntity(UUID id, String tenantId, String externalId, String username,
                String email, String phoneNumber, String emailHash, String phoneNumberHash,
                UserStatus status, KycStatus kycStatus,
                LocalDateTime createdAt, LocalDateTime updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.externalId = externalId;
        this.username = username;
        this.email = email;
        this.phoneNumber = phoneNumber;
        this.emailHash = emailHash;
        this.phoneNumberHash = phoneNumberHash;
        this.status = status;
        this.kycStatus = kycStatus;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getExternalId() {
        return externalId;
    }

    public void setExternalId(String externalId) {
        this.externalId = externalId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getEmailHash() {
        return emailHash;
    }

    public void setEmailHash(String emailHash) {
        this.emailHash = emailHash;
    }

    public String getPhoneNumberHash() {
        return phoneNumberHash;
    }

    public void setPhoneNumberHash(String phoneNumberHash) {
        this.phoneNumberHash = phoneNumberHash;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }

    public KycStatus getKycStatus() {
        return kycStatus;
    }

    public void setKycStatus(KycStatus kycStatus) {
        this.kycStatus = kycStatus;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private UUID id;
        private String tenantId;
        private String externalId;
        private String username;
        private String email;
        private String phoneNumber;
        private String emailHash;
        private String phoneNumberHash;
        private UserStatus status;
        private KycStatus kycStatus;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;

        public Builder id(UUID id) {
            this.id = id;
            return this;
        }

        public Builder tenantId(String tenantId) {
            this.tenantId = tenantId;
            return this;
        }

        public Builder externalId(String externalId) {
            this.externalId = externalId;
            return this;
        }

        public Builder username(String username) {
            this.username = username;
            return this;
        }

        public Builder email(String email) {
            this.email = email;
            return this;
        }

        public Builder phoneNumber(String phoneNumber) {
            this.phoneNumber = phoneNumber;
            return this;
        }

        public Builder emailHash(String emailHash) {
            this.emailHash = emailHash;
            return this;
        }

        public Builder phoneNumberHash(String phoneNumberHash) {
            this.phoneNumberHash = phoneNumberHash;
            return this;
        }

        public Builder status(UserStatus status) {
            this.status = status;
            return this;
        }

        public Builder kycStatus(KycStatus kycStatus) {
            this.kycStatus = kycStatus;
            return this;
        }

        public Builder createdAt(LocalDateTime createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public Builder updatedAt(LocalDateTime updatedAt) {
            this.updatedAt = updatedAt;
            return this;
        }

        public UserEntity build() {
            return new UserEntity(id, tenantId, externalId, username, email, phoneNumber,
                    emailHash, phoneNumberHash, status, kycStatus, createdAt, updatedAt);
        }
    }
}
