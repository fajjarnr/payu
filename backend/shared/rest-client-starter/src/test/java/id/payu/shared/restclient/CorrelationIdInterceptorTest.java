package id.payu.shared.restclient;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import java.io.IOException;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link CorrelationIdInterceptor} (loop 55):
 * MDC propagation, UUID fallback, respect for pre-existing headers,
 * and request-id propagation only from non-blank MDC.
 */
class CorrelationIdInterceptorTest {

    private final CorrelationIdInterceptor interceptor = new CorrelationIdInterceptor();
    private final byte[] body = new byte[0];

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private HttpRequest requestWithHeaders(HttpHeaders headers) {
        HttpRequest request = mock(HttpRequest.class);
        when(request.getHeaders()).thenReturn(headers);
        return request;
    }

    private ClientHttpRequestExecution executionReturning(ClientHttpResponse response) {
        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        try {
            when(execution.execute(any(HttpRequest.class), any(byte[].class))).thenReturn(response);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return execution;
    }

    @Test
    void propagatesCorrelationIdFromMdc() throws Exception {
        MDC.put(CorrelationIdInterceptor.MDC_CORRELATION_ID_KEY, "corr-123");
        HttpHeaders headers = new HttpHeaders();
        HttpRequest request = requestWithHeaders(headers);
        ClientHttpResponse expected = mock(ClientHttpResponse.class);

        ClientHttpResponse result = interceptor.intercept(request, body, executionReturning(expected));
        assertThat(headers.getFirst(CorrelationIdInterceptor.CORRELATION_ID_HEADER)).isEqualTo("corr-123");
        assertThat(result).isSameAs(expected);
    }

    @Test
    void generatesUuidWhenMdcAbsentOrBlank() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        HttpRequest request = requestWithHeaders(headers);

        interceptor.intercept(request, body, executionReturning(mock(ClientHttpResponse.class)));

        String generated = headers.getFirst(CorrelationIdInterceptor.CORRELATION_ID_HEADER);
        assertThat(generated).isNotBlank();
        assertThat(UUID.fromString(generated).version()).isEqualTo(4);
        assertThat(headers.getFirst(CorrelationIdInterceptor.REQUEST_ID_HEADER)).isNull();

        MDC.put(CorrelationIdInterceptor.MDC_CORRELATION_ID_KEY, "  ");
        HttpHeaders blankHeaders = new HttpHeaders();
        interceptor.intercept(requestWithHeaders(blankHeaders), body,
                executionReturning(mock(ClientHttpResponse.class)));
        assertThat(UUID.fromString(blankHeaders.getFirst(CorrelationIdInterceptor.CORRELATION_ID_HEADER)).version())
                .isEqualTo(4);
    }

    @Test
    void doesNotOverwritePreExistingCorrelationHeader() throws Exception {
        MDC.put(CorrelationIdInterceptor.MDC_CORRELATION_ID_KEY, "from-mdc");
        HttpHeaders headers = new HttpHeaders();
        headers.set(CorrelationIdInterceptor.CORRELATION_ID_HEADER, "already-there");

        interceptor.intercept(requestWithHeaders(headers), body,
                executionReturning(mock(ClientHttpResponse.class)));

        assertThat(headers.getFirst(CorrelationIdInterceptor.CORRELATION_ID_HEADER)).isEqualTo("already-there");
    }

    @Test
    void propagatesRequestIdOnlyFromNonBlankMdc() throws Exception {
        MDC.put(CorrelationIdInterceptor.MDC_CORRELATION_ID_KEY, "corr-1");
        MDC.put(CorrelationIdInterceptor.MDC_REQUEST_ID_KEY, "req-9");
        HttpHeaders headers = new HttpHeaders();

        interceptor.intercept(requestWithHeaders(headers), body,
                executionReturning(mock(ClientHttpResponse.class)));

        assertThat(headers.getFirst(CorrelationIdInterceptor.REQUEST_ID_HEADER)).isEqualTo("req-9");

        MDC.put(CorrelationIdInterceptor.MDC_REQUEST_ID_KEY, "  ");
        HttpHeaders blankHeaders = new HttpHeaders();
        interceptor.intercept(requestWithHeaders(blankHeaders), body,
                executionReturning(mock(ClientHttpResponse.class)));
        assertThat(blankHeaders.getFirst(CorrelationIdInterceptor.REQUEST_ID_HEADER)).isNull();
    }

    @Test
    void doesNotOverwritePreExistingRequestIdHeader() throws Exception {
        MDC.put(CorrelationIdInterceptor.MDC_REQUEST_ID_KEY, "from-mdc");
        HttpHeaders headers = new HttpHeaders();
        headers.set(CorrelationIdInterceptor.REQUEST_ID_HEADER, "already-there");

        interceptor.intercept(requestWithHeaders(headers), body,
                executionReturning(mock(ClientHttpResponse.class)));

        assertThat(headers.getFirst(CorrelationIdInterceptor.REQUEST_ID_HEADER)).isEqualTo("already-there");
    }
}
