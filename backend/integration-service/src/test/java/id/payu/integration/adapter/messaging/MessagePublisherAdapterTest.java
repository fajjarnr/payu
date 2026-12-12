package id.payu.integration.adapter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import id.payu.integration.domain.model.IntegrationMessage;
import id.payu.outbox.service.OutboxService;
import java.util.Map;
import org.apache.camel.ProducerTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

/**
 * Loop 171 pins: {@link MessagePublisherPort#routeInternal} documents
 * "route response body (if any); empty string otherwise" — a null body from
 * the unchecked Camel cast must surface as {@code ""}, never null (callers
 * put it verbatim into response bodies). Same coalesce on sendHttp.
 */
class MessagePublisherAdapterTest {

    private ProducerTemplate producerTemplate;
    private RestTemplate restTemplate;
    private MessagePublisherAdapter adapter;
    private IntegrationMessage message;

    @BeforeEach
    void setUp() {
        producerTemplate = mock(ProducerTemplate.class);
        restTemplate = mock(RestTemplate.class);
        adapter = new MessagePublisherAdapter(mock(OutboxService.class), restTemplate, producerTemplate);
        message = mock(IntegrationMessage.class);
        when(message.getMessageId()).thenReturn("msg-171");
    }

    @Test
    void routeInternalWithoutHeadersNullBodyReturnsEmptyString() {
        when(producerTemplate.requestBody(eq("direct:soap-out"), eq(message), eq(String.class)))
                .thenReturn(null);

        assertThat(adapter.routeInternal("direct:soap-out", message, Map.of())).isEmpty();
    }

    @Test
    void routeInternalWithHeadersNullBodyReturnsEmptyString() {
        when(producerTemplate.requestBodyAndHeaders(
                eq("direct:soap-out"), eq(message), anyMap(), eq(String.class)))
                .thenReturn(null);

        assertThat(adapter.routeInternal("direct:soap-out", message, Map.of("h", "v"))).isEmpty();
    }

    @Test
    void routeInternalNonNullBodyPassesThroughVerbatim() {
        when(producerTemplate.requestBody(eq("direct:soap-out"), eq(message), eq(String.class)))
                .thenReturn("<resp>ok</resp>");

        assertThat(adapter.routeInternal("direct:soap-out", message, Map.of())).isEqualTo("<resp>ok</resp>");
    }

    @Test
    void sendHttpNullBodyReturnsEmptyString() {
        when(restTemplate.postForObject(anyString(), any(), eq(String.class))).thenReturn(null);

        assertThat(adapter.sendHttp("https://example.invalid/x", "payload")).isEmpty();
    }

    @Test
    void sendHttpNonNullBodyPassesThroughVerbatim() {
        when(restTemplate.postForObject(anyString(), any(), eq(String.class))).thenReturn("fine");

        assertThat(adapter.sendHttp("https://example.invalid/x", "payload")).isEqualTo("fine");
    }
}
