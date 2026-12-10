package id.payu.partner.adapter.persistence.repository;

import id.payu.partner.adapter.persistence.entity.WebhookAttemptEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WebhookAttemptRepository extends JpaRepository<WebhookAttemptEntity, Long> {

    long countByDelivery_Id(Long deliveryId);

    List<WebhookAttemptEntity> findByDelivery_IdOrderByAttemptNumberAsc(Long deliveryId);
}
