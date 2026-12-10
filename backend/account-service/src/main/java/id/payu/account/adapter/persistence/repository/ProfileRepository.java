package id.payu.account.adapter.persistence.repository;

import id.payu.account.adapter.persistence.entity.ProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface ProfileRepository extends JpaRepository<ProfileEntity, UUID> {
    // ACCOUNT-PROFILE-NIK-PARITY-001 (loop 28): findByNik(ciphertext) deleted —
    // zero callers and random-IV ciphertext can never equality-match. Tenant
    // scope is an explicit predicate (loop-25 lesson), not the session filter.
    boolean existsByNikHashAndTenantId(String nikHash, String tenantId);
}
