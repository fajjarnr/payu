package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.partner.application.service.ApiKeyService;
import id.payu.partner.interfaces.dto.ApiKeyDTO;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of ApiKeyController (partner-service).
 *
 * <p>No prior ApiKey controller test exists. Partner BaseController:
 * created = 201 with NO Location header, noContent = 204 null body.
 * ApiKeyController returns ResponseEntity&lt;?&gt; so bodies need an
 * ApiResponse cast. BYPASSED and NOT claimed: class @PreAuthorize,
 * @Audited, @Valid (note updateApiKey has none). No try/catch in the
 * controller — service exceptions propagate (one representative pin).
 */
class ApiKeyControllerTest {

    private ApiKeyController controller;
    private ApiKeyService service;

    @BeforeEach
    void setUp() {
        service = mock(ApiKeyService.class);
        controller = new ApiKeyController(service);
    }

    @Test
    void create201CaptorSameDtoAssertSameDataNoLocation() {
        ApiKeyDTO dto = new ApiKeyDTO();
        ApiKeyDTO createdKey = new ApiKeyDTO();
        when(service.createApiKey(eq(7L), any())).thenReturn(createdKey);

        ResponseEntity<?> r = controller.createApiKey(7L, dto);
        @SuppressWarnings("unchecked")
        ApiResponse<ApiKeyDTO> body = (ApiResponse<ApiKeyDTO>) r.getBody();

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        assertTrue(body.isSuccess());
        assertSame(createdKey, body.getData());
        ArgumentCaptor<ApiKeyDTO> captor = ArgumentCaptor.forClass(ApiKeyDTO.class);
        verify(service).createApiKey(eq(7L), captor.capture());
        assertSame(dto, captor.getValue());
    }

    @Test
    void listOkAssertSameList() {
        List<ApiKeyDTO> keys = List.of(new ApiKeyDTO(), new ApiKeyDTO());
        when(service.listApiKeys(7L)).thenReturn(keys);

        ResponseEntity<?> r = controller.listApiKeys(7L);
        @SuppressWarnings("unchecked")
        ApiResponse<List<ApiKeyDTO>> body = (ApiResponse<List<ApiKeyDTO>>) r.getBody();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(body.isSuccess());
        assertSame(keys, body.getData());
        verify(service).listApiKeys(7L);
    }

    @Test
    void getOkCaptor() {
        ApiKeyDTO key = new ApiKeyDTO();
        when(service.getApiKey(7L, 9L)).thenReturn(key);

        ResponseEntity<?> r = controller.getApiKey(7L, 9L);
        @SuppressWarnings("unchecked")
        ApiResponse<ApiKeyDTO> body = (ApiResponse<ApiKeyDTO>) r.getBody();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(key, body.getData());
        verify(service).getApiKey(7L, 9L);
    }

    @Test
    void updateCaptorSameDto() {
        ApiKeyDTO dto = new ApiKeyDTO();
        ApiKeyDTO updated = new ApiKeyDTO();
        when(service.updateApiKey(eq(7L), eq(9L), any())).thenReturn(updated);

        ResponseEntity<?> r = controller.updateApiKey(7L, 9L, dto);
        @SuppressWarnings("unchecked")
        ApiResponse<ApiKeyDTO> body = (ApiResponse<ApiKeyDTO>) r.getBody();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(updated, body.getData());
        ArgumentCaptor<ApiKeyDTO> captor = ArgumentCaptor.forClass(ApiKeyDTO.class);
        verify(service).updateApiKey(eq(7L), eq(9L), captor.capture());
        assertSame(dto, captor.getValue());
    }

    @Test
    void rotateOkCaptor() {
        ApiKeyDTO rotated = new ApiKeyDTO();
        when(service.rotateApiKey(7L, 9L)).thenReturn(rotated);

        ResponseEntity<?> r = controller.rotateApiKey(7L, 9L);
        @SuppressWarnings("unchecked")
        ApiResponse<ApiKeyDTO> body = (ApiResponse<ApiKeyDTO>) r.getBody();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(rotated, body.getData());
        verify(service).rotateApiKey(7L, 9L);
    }

    @Test
    void revokeNullBodyReasonNull204() {
        ResponseEntity<?> r = controller.revokeApiKey(7L, 9L, null);

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(service).revokeApiKey(eq(7L), eq(9L), isNull());
    }

    @Test
    void revokeReasonVerbatim() {
        ResponseEntity<?> r = controller.revokeApiKey(7L, 9L, Map.of("reason", "compromised"));

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        verify(service).revokeApiKey(7L, 9L, "compromised");
    }

    @Test
    void revokeBlankReasonVerbatimNotNormalized() {
        controller.revokeApiKey(7L, 9L, Map.of("reason", ""));

        verify(service).revokeApiKey(7L, 9L, "");
    }

    @Test
    void revokeEmptyMapReasonNull() {
        controller.revokeApiKey(7L, 9L, Map.of());

        verify(service).revokeApiKey(eq(7L), eq(9L), isNull());
    }

    @Test
    void revokeMapWithoutReasonKeyNull() {
        controller.revokeApiKey(7L, 9L, Map.of("other", "x"));

        verify(service).revokeApiKey(eq(7L), eq(9L), isNull());
    }

    @Test
    void useCaseExceptionPropagatesSameInstanceCreate() {
        RuntimeException boom = new RuntimeException("max keys reached");
        doThrow(boom).when(service).createApiKey(any(), any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.createApiKey(7L, new ApiKeyDTO()));
        assertSame(boom, thrown);
    }
}
