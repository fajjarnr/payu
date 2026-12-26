package id.payu.account.adapter.persistence;

import id.payu.account.adapter.persistence.entity.ProfileEntity;
import id.payu.account.adapter.persistence.entity.UserEntity;
import id.payu.account.adapter.persistence.repository.ProfileRepository;
import id.payu.account.adapter.persistence.repository.UserRepository;
import id.payu.security.crypto.BlindIndexService;
import id.payu.security.multitenancy.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class UserBlindIndexBackfillBatchTest {

    private static final String KEY = "01234567890123456789012345678901";
    private final BlindIndexService blindIndex = new BlindIndexService(KEY, "v2", "");
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ProfileRepository profileRepository = mock(ProfileRepository.class);
    private final UserBlindIndexBackfillBatch batch =
            new UserBlindIndexBackfillBatch(userRepository, profileRepository, blindIndex);

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void claimsRowsWithSkipLockedAndBackfillsMissingHashes() throws Exception {
        TenantContext.setTenantId("tenant-prev");
        UUID userId = UUID.randomUUID();
        UserEntity user = UserEntity.builder()
                .id(userId)
                .email(" Customer1@Payu.Fajjjar.My.Id ")
                .phoneNumber(" +6281234567890 ")
                .build();
        ProfileEntity profile = ProfileEntity.builder()
                .id(userId)
                .nik(" 3201234567890001 ")
                .build();
        when(userRepository.lockNextBlindIndexBatch(UserBlindIndexBackfillBatch.BATCH_SIZE))
                .thenReturn(List.of(user));
        when(profileRepository.lockNextBlindIndexBatch(UserBlindIndexBackfillBatch.BATCH_SIZE))
                .thenReturn(List.of(profile));

        int migrated = batch.migrateNextBatch();

        assertThat(migrated).isEqualTo(2);
        assertThat(user.getEmailHash())
                .isEqualTo(blindIndex.index("customer1@payu.fajjjar.my.id"));
        assertThat(user.getPhoneNumberHash()).isEqualTo(blindIndex.index("+6281234567890"));
        assertThat(profile.getNikHash()).isEqualTo(blindIndex.index("3201234567890001"));
        verify(userRepository).saveAllAndFlush(List.of(user));
        verify(profileRepository).saveAllAndFlush(List.of(profile));
        assertThat(TenantContext.getTenantId()).isEqualTo("tenant-prev");
        assertThat(TenantContext.isExplicitlySet()).isTrue();

        Query userQuery = UserRepository.class
                .getMethod("lockNextBlindIndexBatch", int.class)
                .getAnnotation(Query.class);
        Query profileQuery = ProfileRepository.class
                .getMethod("lockNextBlindIndexBatch", int.class)
                .getAnnotation(Query.class);
        assertThat(userQuery.value()).contains("FOR UPDATE SKIP LOCKED");
        assertThat(profileQuery.value()).contains("FOR UPDATE SKIP LOCKED");
    }

    @Test
    void preservesExistingHashesAndClearsUnsetTenantContext() {
        UserEntity user = UserEntity.builder()
                .id(UUID.randomUUID())
                .email("existing@example.com")
                .phoneNumber("+628111111111")
                .emailHash("existing-email-hash")
                .build();
        when(userRepository.lockNextBlindIndexBatch(UserBlindIndexBackfillBatch.BATCH_SIZE))
                .thenReturn(List.of(user));
        when(profileRepository.lockNextBlindIndexBatch(UserBlindIndexBackfillBatch.BATCH_SIZE))
                .thenReturn(List.of());

        batch.migrateNextBatch();

        assertThat(user.getEmailHash()).isEqualTo("existing-email-hash");
        assertThat(user.getPhoneNumberHash()).isEqualTo(blindIndex.index("+628111111111"));
        assertThat(TenantContext.isExplicitlySet()).isFalse();
        assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
    }

    @Test
    void runnerStopsPollingAfterDrainAndRetriesAfterFailure() {
        UserBlindIndexBackfillBatch mockedBatch = mock(UserBlindIndexBackfillBatch.class);
        when(mockedBatch.migrateNextBatch())
                .thenThrow(new IllegalStateException("db busy"))
                .thenReturn(1)
                .thenReturn(0);
        UserBlindIndexBackfillRunner runner = new UserBlindIndexBackfillRunner(mockedBatch);

        runner.runNextBatch();
        runner.runNextBatch();
        runner.runNextBatch();
        runner.runNextBatch();

        verify(mockedBatch, times(2)).migrateNextBatch();
    }
}
