package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.application.service.GatewayDispatchService;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of PartnerV10ContractResource (/v1.0 SNAP-BI entry).
 *
 * <p>Plain-unit harness (NOT the sibling @QuarkusTest PartnerContractResourceTest,
 * which never exercises /v1.0): each verb must delegate verbatim to
 * GatewayDispatchService.dispatch("v1.0/" + path, VERB, body, headers, uriInfo)
 * and return the dispatcher's Uni untouched. @PathParam regex extraction is
 * container surface, not claimed by these direct calls.
 */
class PartnerV10ContractResourceTest {

    private PartnerV10ContractResource resource;
    private GatewayDispatchService dispatcher;
    private HttpHeaders headers;
    private UriInfo uriInfo;
    private Uni<Response> upstreamUni;

    @BeforeEach
    void setUp() {
        resource = new PartnerV10ContractResource();
        dispatcher = mock(GatewayDispatchService.class);
        headers = mock(HttpHeaders.class);
        uriInfo = mock(UriInfo.class);
        upstreamUni = Uni.createFrom().nullItem();
        when(dispatcher.dispatch(anyString(), anyString(), any(), any(), any())).thenReturn(upstreamUni);
        resource.dispatcher = dispatcher;
        resource.uriInfo = uriInfo;
    }

    private void assertDispatch(String expectedPath, String expectedMethod, String expectedBody) {
        ArgumentCaptor<String> paths = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> methods = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> bodies = ArgumentCaptor.forClass(String.class);
        verify(dispatcher).dispatch(paths.capture(), methods.capture(), bodies.capture(),
                eq(headers), eq(uriInfo));
        assertEquals(expectedPath, paths.getValue());
        assertEquals(expectedMethod, methods.getValue());
 assertSame(expectedBody, bodies.getValue());
    }

    @Test
    void getDelegatesWithV10PrefixGetVerbAndNullBody() {
        Uni<Response> result = resource.get("access-token/b2b", headers);

        assertSame(upstreamUni, result);
        assertDispatch("v1.0/access-token/b2b", "GET", null);
    }

    @Test
    void postDelegatesBodySameInstance() {
        String body = "{\"grant_type\":\"client_credentials\"}";

        Uni<Response> result = resource.post("access-token/b2b", body, headers);

        assertSame(upstreamUni, result);
        assertDispatch("v1.0/access-token/b2b", "POST", body);
    }

    @Test
    void putDelegatesWithPutVerb() {
        assertSame(upstreamUni, resource.put("transfer-va/payment", "B", headers));
        assertDispatch("v1.0/transfer-va/payment", "PUT", "B");
    }

    @Test
    void deleteDelegatesWithDeleteVerbAndBody() {
        assertSame(upstreamUni, resource.delete("accounts/1", "D", headers));
        assertDispatch("v1.0/accounts/1", "DELETE", "D");
    }

    @Test
    void patchDelegatesWithPatchVerbAndBody() {
        assertSame(upstreamUni, resource.patch("accounts/1", "P", headers));
        assertDispatch("v1.0/accounts/1", "PATCH", "P");
    }

    @Test
    void emptyPathDelegatesBarePrefix() {
        resource.get("", headers);

        assertDispatch("v1.0/", "GET", null);
    }

    @Test
    void nullHeadersAndBodyPassThroughVerbatim() {
        resource.post("x", null, null);

        ArgumentCaptor<String> paths = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> bodies = ArgumentCaptor.forClass(String.class);
        verify(dispatcher).dispatch(paths.capture(), eq("POST"), bodies.capture(), eq(null), eq(uriInfo));
        assertEquals("v1.0/x", paths.getValue());
        assertNull(bodies.getValue());
    }
}
