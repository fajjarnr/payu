package id.payu.account.adapter.persistence.repository;

import id.payu.account.adapter.persistence.entity.ProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ProfileRepository extends JpaRepository<ProfileEntity, UUID> {
    // ACCOUNT-PROFILE-NIK-PARITY-001 (loop 28): findByNik(ciphertext) deleted —
    // zero callers and random-IV ciphertext can never equality-match. Tenant
    // scope is an explicit predicate (loop-25 lesson), not the session filter.
    boolean existsByNikHashAndTenantId(String nikHash, String tenantId);

    // ACCOUNT-BLINDINDEX-REINDEX-001: claim legacy profiles missing nik_hash.
    @Query(value = """
            SELECT * FROM profiles
            WHERE nik_hash IS NULL
            ORDER BY id
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<ProfileEntity> lockNextBlindIndexBatch(@Param("batchSize") int batchSize);
}
