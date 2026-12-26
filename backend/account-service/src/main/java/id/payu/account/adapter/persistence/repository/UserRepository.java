package id.payu.account.adapter.persistence.repository;

import id.payu.account.adapter.persistence.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<UserEntity, UUID> {
    Optional<UserEntity> findByExternalId(String externalId);
    // ACCOUNT-003-RLS (loop 25): blind-index lookups are tenant-scoped by
    // explicit predicate — the Hibernate session filter proved unreliable
    // (enablement raced session binding), so PII isolation must not rely on it.
    Optional<UserEntity> findByEmailHashAndTenantId(String emailHash, String tenantId);
    Optional<UserEntity> findByPhoneNumberHashAndTenantId(String phoneNumberHash, String tenantId);
    boolean existsByEmailHashAndTenantId(String emailHash, String tenantId);
    boolean existsByUsernameAndTenantId(String username, String tenantId);

    // ACCOUNT-BLINDINDEX-REINDEX-001: claim legacy rows missing blind indexes.
    @Query(value = """
            SELECT * FROM users
            WHERE (email_hash IS NULL AND email IS NOT NULL)
               OR (phone_number_hash IS NULL AND phone_number IS NOT NULL)
            ORDER BY created_at, id
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UserEntity> lockNextBlindIndexBatch(@Param("batchSize") int batchSize);
}
