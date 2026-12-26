package id.payu.account.adapter.persistence;

import id.payu.account.adapter.persistence.repository.AccountRepository;
import id.payu.account.adapter.persistence.repository.ProfileRepository;
import id.payu.account.adapter.persistence.repository.UserRepository;
import id.payu.account.domain.model.User;
import id.payu.account.domain.port.out.UserPersistencePort;
import id.payu.account.adapter.persistence.entity.ProfileEntity;
import id.payu.security.crypto.BlindIndexService;
import id.payu.security.multitenancy.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import id.payu.account.adapter.persistence.entity.KycStatus;
import id.payu.account.adapter.persistence.entity.UserStatus;

@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements UserPersistencePort {

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final AccountRepository accountRepository;
    private final BlindIndexService blindIndexService;

    @Override
    @Transactional
    public User save(User user) {
        id.payu.account.adapter.persistence.entity.UserEntity userEntity = toEntity(user);
        userEntity.setEmailHash(indexEmail(user.getEmail()));
        userEntity.setPhoneNumberHash(indexPhone(user.getPhoneNumber()));
        id.payu.account.adapter.persistence.entity.UserEntity savedEntity = userRepository.save(userEntity);
        
        if (user.getFullName() != null || user.getNik() != null) {
            ProfileEntity profile = profileRepository.findById(savedEntity.getId())
                    .orElse(ProfileEntity.builder().user(savedEntity).build());
            
            profile.setFullName(user.getFullName());
            profile.setNik(user.getNik());
            profile.setNikHash(indexNik(user.getNik()));
            profileRepository.save(profile);
        }
        
        return toDomain(savedEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findById(UUID id) {
        return userRepository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return findByEmailHash(indexEmail(email));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        return userRepository.existsByEmailHashAndTenantId(indexEmail(email), TenantContext.getTenantId());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByUsername(String username) {
        return userRepository.existsByUsernameAndTenantId(username, TenantContext.getTenantId());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByNik(String nik) {
        String hash = indexNik(nik);
        return hash != null && profileRepository.existsByNikHashAndTenantId(hash, TenantContext.getTenantId());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findByExternalId(String externalId) {
        return userRepository.findByExternalId(externalId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findByPhoneNumber(String phoneNumber) {
        String hash = indexPhone(phoneNumber);
        return hash == null
                ? Optional.empty()
                : userRepository.findByPhoneNumberHashAndTenantId(hash, TenantContext.getTenantId()).map(this::toDomain);
    }

    private Optional<User> findByEmailHash(String emailHash) {
        return emailHash == null ? Optional.empty() : userRepository.findByEmailHashAndTenantId(emailHash, TenantContext.getTenantId()).map(this::toDomain);
    }

    private String indexEmail(String email) {
        return email == null || email.isBlank()
                ? null
                : blindIndexService.index(email.trim().toLowerCase(Locale.ROOT));
    }

    private String indexPhone(String phoneNumber) {
        return phoneNumber == null || phoneNumber.isBlank()
                ? null
                : blindIndexService.index(phoneNumber.trim());
    }

    private String indexNik(String nik) {
        return nik == null || nik.isBlank()
                ? null
                : blindIndexService.index(nik.trim());
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<UUID> findAccountIdsByUserId(UUID userId) {
        return accountRepository.findByUserId(userId).stream()
                .map(id.payu.account.adapter.persistence.entity.AccountEntity::getId)
                .collect(java.util.stream.Collectors.toList());
    }


    private User toDomain(id.payu.account.adapter.persistence.entity.UserEntity entity) {
        Optional<ProfileEntity> profileOpt = profileRepository.findById(entity.getId());
        
        return User.builder()
                .id(entity.getId())
                .externalId(entity.getExternalId())
                .username(entity.getUsername())
                .email(entity.getEmail())
                .phoneNumber(entity.getPhoneNumber())
                .fullName(profileOpt.map(ProfileEntity::getFullName).orElse(null))
                .nik(profileOpt.map(ProfileEntity::getNik).orElse(null))
                .status(id.payu.account.domain.model.UserStatus.valueOf(entity.getStatus().name()))
                .kycStatus(id.payu.account.domain.model.KycStatus.valueOf(entity.getKycStatus().name()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private id.payu.account.adapter.persistence.entity.UserEntity toEntity(User domain) {
        return id.payu.account.adapter.persistence.entity.UserEntity.builder()
                .id(domain.getId())
                .externalId(domain.getExternalId())
                .username(domain.getUsername())
                .email(domain.getEmail())
                .phoneNumber(domain.getPhoneNumber())
                .status(id.payu.account.adapter.persistence.entity.UserStatus.valueOf(domain.getStatus().name()))
                .kycStatus(id.payu.account.adapter.persistence.entity.KycStatus.valueOf(domain.getKycStatus().name()))
                .createdAt(domain.getCreatedAt())
                .updatedAt(domain.getUpdatedAt())
                .build();
    }
}
