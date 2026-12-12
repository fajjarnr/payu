package id.payu.partner.application.service;

import id.payu.partner.adapter.persistence.entity.PartnerCertificateEntity;
import id.payu.partner.adapter.persistence.repository.PartnerCertificateRepository;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class CertificateRotationService {

    private static final Logger LOG = LoggerFactory.getLogger(CertificateRotationService.class);
    private static final int DEFAULT_ROTATION_DAYS = 90;

    @Autowired
    CertificateService certificateService;

    @Autowired
    PartnerCertificateRepository certificateRepository;

    @Transactional
    public void rotateCertificate(Long certificateId, int newValidityDays) {
        PartnerCertificateEntity oldCert = certificateRepository.findById(certificateId).orElse(null);
        if (oldCert == null) {
            throw new IllegalArgumentException("Certificate not found with id: " + certificateId);
        }

        Long partnerId = oldCert.getPartner().getId();

        try {
            PartnerCertificateEntity newCert = certificateService.generateKeyPairAndStore(partnerId, newValidityDays);

            oldCert.setActive(false);
            certificateRepository.save(oldCert);

            LOG.info("Successfully rotated certificate for partner {}. Old cert ID: {}, New cert ID: {}",
                    partnerId, certificateId, newCert.getId());
        } catch (Exception e) {
            LOG.error("Failed to rotate certificate for partner " + partnerId, e);
            throw new RuntimeException("Certificate rotation failed", e);
        }
    }

    @Transactional
    public void rotateCertificate(Long certificateId) {
        rotateCertificate(certificateId, DEFAULT_ROTATION_DAYS);
    }

    // BUG-BE-047: Added scheduled trigger for automatic certificate rotation
    @SchedulerLock(name = "CertificateRotationService_scheduledRotateExpiringCertificates", lockAtLeastFor = "PT1S", lockAtMostFor = "PT1H")
    @Scheduled(cron = "0 0 8 * * *") // Daily at 8 AM
    @Transactional
    public void scheduledRotateExpiringCertificates() {
        LOG.info("Running scheduled certificate rotation check...");
        try {
            rotateExpiringCertificates(30);
        } catch (Exception e) {
            LOG.error("Unexpected error occurred during scheduled certificate rotation", e);
        }
    }

    @Transactional
    public int rotateExpiringCertificates(int daysUntilExpiry) {
        List<PartnerCertificateEntity> expiringCerts = certificateRepository.findExpiringSoon(null, daysUntilExpiry);

        int rotatedCount = 0;
        for (PartnerCertificateEntity cert : expiringCerts) {
            try {
                rotateCertificate(cert.getId());
                rotatedCount++;
            } catch (Exception e) {
                LOG.error("Failed to rotate expiring certificate ID: " + cert.getId(), e);
            }
        }

        LOG.info("Rotated {} out of {} expiring certificates", rotatedCount, expiringCerts.size());
        return rotatedCount;
    }

    @Transactional
    public int rotateAllExpiredCertificates() {
        List<PartnerCertificateEntity> expiredCerts = certificateRepository.findExpiredCertificates();

        int rotatedCount = 0;
        for (PartnerCertificateEntity cert : expiredCerts) {
            try {
                rotateCertificate(cert.getId());
                rotatedCount++;
            } catch (Exception e) {
                LOG.error("Failed to rotate expired certificate ID: " + cert.getId(), e);
            }
        }

        LOG.info("Rotated {} out of {} expired certificates", rotatedCount, expiredCerts.size());
        return rotatedCount;
    }

    @Transactional
    public void rotateCertificateForPartner(Long partnerId, int newValidityDays) {
        List<PartnerCertificateEntity> certs = certificateRepository.findByPartnerId(partnerId);

        PartnerCertificateEntity activeCert = null;
        for (PartnerCertificateEntity cert : certs) {
            if (cert.isActive()) {
                activeCert = cert;
                break;
            }
        }

        if (activeCert == null) {
            try {
                certificateService.generateKeyPairAndStore(partnerId, newValidityDays);
                LOG.info("Generated new certificate for partner {} (no active cert found)", partnerId);
            } catch (IllegalArgumentException e) {
                // CERT-ROTATEALL-IAE-500-001 (auditor must-fix): client-caused
                // IAEs (e.g. unknown partner from generateKeyPairAndStore) must
                // reach the controller's 404 branch unwrapped — wrapping them
                // in RuntimeException would silently turn them back into 500.
                throw e;
            } catch (Exception e) {
                LOG.error("Failed to generate certificate for partner " + partnerId, e);
                throw new RuntimeException("Certificate generation failed", e);
            }
        } else {
            rotateCertificate(activeCert.getId(), newValidityDays);
        }
    }

    public boolean shouldRotateCertificate(PartnerCertificateEntity cert, int rotationThresholdDays) {
        if (!cert.isActive()) {
            return false;
        }

        if (cert.isExpired()) {
            return true;
        }

        java.time.LocalDateTime threshold = java.time.LocalDateTime.now().plusDays(rotationThresholdDays);
        return cert.getValidTo().isBefore(threshold);
    }
}
