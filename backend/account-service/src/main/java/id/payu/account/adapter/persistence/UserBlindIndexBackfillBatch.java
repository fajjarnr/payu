package id.payu.account.adapter.persistence;

import id.payu.account.adapter.persistence.entity.ProfileEntity;
import id.payu.account.adapter.persistence.entity.UserEntity;
import id.payu.account.adapter.persistence.repository.ProfileRepository;
import id.payu.account.adapter.persistence.repository.UserRepository;
import id.payu.security.crypto.BlindIndexService;
import id.payu.security.multitenancy.TenantContext;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * ACCOUNT-BLINDINDEX-REINDEX-001: backfills legacy NULL blind-index columns
 * from decrypted plaintext. Runs in a SYSTEM RLS transaction and clears the
 * explicit tenant context before flushing so TenantEntityListener does not
 * reject rows belonging to different tenants in one batch.
 */
@Component
@RequiredArgsConstructor
public class UserBlindIndexBackfillBatch {

    public static final int BATCH_SIZE = 100;

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final BlindIndexService blindIndexService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int migrateNextBatch() {
        String previousTenant = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        try {
            TenantContext.setTenantId("SYSTEM");
            List<UserEntity> users = userRepository.lockNextBlindIndexBatch(BATCH_SIZE);
            List<ProfileEntity> profiles = profileRepository.lockNextBlindIndexBatch(BATCH_SIZE);

            for (UserEntity user : users) {
                if (user.getEmailHash() == null) {
                    user.setEmailHash(indexEmail(user.getEmail()));
                }
                if (user.getPhoneNumberHash() == null) {
                    user.setPhoneNumberHash(indexPhone(user.getPhoneNumber()));
                }
            }
            for (ProfileEntity profile : profiles) {
                if (profile.getNikHash() == null) {
                    profile.setNikHash(indexNik(profile.getNik()));
                }
            }

            if (users.isEmpty() && profiles.isEmpty()) {
                return 0;
            }

            // RLS GUC is already bound to SYSTEM for this transaction. Clearing
            // the explicit context lets @PreUpdate accept rows of any tenant.
            TenantContext.clear();
            if (!users.isEmpty()) {
                userRepository.saveAllAndFlush(users);
            }
            if (!profiles.isEmpty()) {
                profileRepository.saveAllAndFlush(profiles);
            }
            return users.size() + profiles.size();
        } finally {
            if (previousExplicit) {
                TenantContext.setTenantId(previousTenant);
            } else {
                TenantContext.clear();
            }
        }
    }

    private String indexEmail(String email) {
        return email == null || email.isBlank()
                ? null
                : blindIndexService.index(email.trim().toLowerCase(Locale.ROOT));
    }

    private String indexPhone(String phone) {
        return phone == null || phone.isBlank()
                ? null
                : blindIndexService.index(phone.trim());
    }

    private String indexNik(String nik) {
        return nik == null || nik.isBlank()
                ? null
                : blindIndexService.index(nik.trim());
    }
}
