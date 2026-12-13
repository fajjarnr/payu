package id.payu.partner.application.service;

import id.payu.partner.adapter.persistence.entity.PartnerEntity;
import id.payu.partner.adapter.persistence.entity.WebhookAttemptEntity;
import id.payu.partner.adapter.persistence.entity.WebhookDeliveryEntity;
import id.payu.partner.adapter.persistence.entity.WebhookSubscriptionEntity;
import id.payu.partner.adapter.persistence.repository.WebhookAttemptRepository;
import id.payu.partner.adapter.persistence.repository.WebhookDeliveryRepository;
import id.payu.partner.adapter.persistence.repository.WebhookSubscriptionRepository;
import id.payu.partner.domain.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Fase 5B: manual replay idempotency, per-attempt recording, event-version header.
 */
@ExtendWith(MockitoExtension.class)
class WebhookReplayAttemptTest {

    @Mock private WebhookSubscriptionRepository subscriptionRepository;
    @Mock private WebhookDeliveryRepository deliveryRepository;
    @Mock private WebhookAttemptRepository attemptRepository;
    @Mock private HttpClient httpClient;

    private WebhookDispatcherService dispatcher;
    private WebhookSubscriptionEntity subscription;

    // No-op manager: TransactionTemplate executes callbacks directly
    // (repositories are mocks here; a Mockito mock returns null tx status).
    private static final PlatformTransactionManager NOOP_TX_MANAGER = new AbstractPlatformTransactionManager() {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return false;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    };

    @BeforeEach
    void setUp() {
        dispatcher = new WebhookDispatcherService(subscriptionRepository, deliveryRepository,
                attemptRepository, httpClient, new WebhookUrlValidatorService(), List.of(), NOOP_TX_MANAGER);

        PartnerEntity partner = new PartnerEntity();
        partner.setId(1L);
        partner.setName("TokoBapak");
        partner.setActive(true);
        partner.setStatus(id.payu.partner.domain.PartnerStatus.ACTIVE);

        subscription = new WebhookSubscriptionEntity(partner, "https://8.8.8.8/webhooks",
                "payment.completed", "whsec_test_secret_123");
        // dispatch reloads the subscription by id inside its per-subscription tx
        org.mockito.Mockito.lenient().when(subscriptionRepository.findById(10L))
                .thenReturn(java.util.Optional.of(subscription));
        subscription.setId(10L);
        subscription.setMaxRetries(3);
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> okResponse() throws Exception {
        HttpResponse<String> r = mock(HttpResponse.class);
        when(r.statusCode()).thenReturn(200);
        when(r.body()).thenReturn("OK");
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(r);
        return r;
    }

    @Test
    @DisplayName("replay resends same payload under same event id without creating a new delivery")
    void replayResendsSamePayload() throws Exception {
        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                subscription, "evt_replay01", "payment.completed", "{\"id\":\"evt_replay01\"}");
        delivery.setId(700L);
        delivery.setStatus(Status.EXHAUSTED);
        delivery.setAttemptCount(3);
        delivery.setMaxAttempts(3);

        when(deliveryRepository.findById(700L)).thenReturn(java.util.Optional.of(delivery));
        when(deliveryRepository.save(any(WebhookDeliveryEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(attemptRepository.countByDelivery_Id(700L)).thenReturn(3L);
        okResponse();

        WebhookDeliveryEntity result = dispatcher.replayDelivery(700L);

        assertEquals("evt_replay01", result.getEventId());
        assertEquals(Status.DELIVERED, result.getStatus());
        assertEquals("{\"id\":\"evt_replay01\"}", result.getPayload());
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any());
        assertEquals("evt_replay01", captor.getValue().headers()
                .firstValue("X-PayU-Event-Id").orElse(""));
    }

    @Test
    @DisplayName("replay while DELIVERING is a no-op (concurrent replay idempotency)")
    void replayWhileDeliveringIsNoop() throws Exception {
        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                subscription, "evt_busy01", "payment.completed", "{}");
        delivery.setId(701L);
        delivery.setStatus(Status.DELIVERING);

        when(deliveryRepository.findById(701L)).thenReturn(java.util.Optional.of(delivery));

        WebhookDeliveryEntity result = dispatcher.replayDelivery(701L);

        assertEquals(Status.DELIVERING, result.getStatus());
        verify(httpClient, never()).send(any(HttpRequest.class), any());
        verify(attemptRepository, never()).save(any());
    }

    @Test
    @DisplayName("each attempt is recorded with number, status and response code")
    void attemptRecordedOnFailure() throws Exception {
        when(subscriptionRepository.findActiveByEventType("payment.completed"))
                .thenReturn(List.of(subscription));
        when(deliveryRepository.save(any(WebhookDeliveryEntity.class))).thenAnswer(inv -> {
            WebhookDeliveryEntity d = inv.getArgument(0);
            d.setId(702L);
            return d;
        });
        when(attemptRepository.countByDelivery_Id(702L)).thenReturn(0L);
        HttpResponse<String> r = mock(HttpResponse.class);
        when(r.statusCode()).thenReturn(500);
        when(r.body()).thenReturn("boom");
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(r);

        dispatcher.dispatch("payment.completed", "evt_attrec1", Map.of("k", "v"));

        ArgumentCaptor<WebhookAttemptEntity> captor = ArgumentCaptor.forClass(WebhookAttemptEntity.class);
        verify(attemptRepository).save(captor.capture());
        WebhookAttemptEntity attempt = captor.getValue();
        assertEquals(1, attempt.getAttemptNumber());
        assertEquals(Status.FAILED.name(), attempt.getStatus());
        assertEquals(500, attempt.getResponseCode());
        assertNotNull(attempt.getAttemptedAt());
    }

    @Test
    @DisplayName("webhook request carries X-PayU-Event-Version header")
    void eventVersionHeaderPresent() throws Exception {
        when(subscriptionRepository.findActiveByEventType("payment.completed"))
                .thenReturn(List.of(subscription));
        when(deliveryRepository.save(any(WebhookDeliveryEntity.class))).thenAnswer(inv -> {
            WebhookDeliveryEntity d = inv.getArgument(0);
            d.setId(703L);
            return d;
        });
        when(attemptRepository.countByDelivery_Id(703L)).thenReturn(0L);
        okResponse();

        dispatcher.dispatch("payment.completed", "evt_ver001", Map.of("k", "v"));

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any());
        assertEquals("1", captor.getValue().headers()
                .firstValue("X-PayU-Event-Version").orElse(""));
    }
}
