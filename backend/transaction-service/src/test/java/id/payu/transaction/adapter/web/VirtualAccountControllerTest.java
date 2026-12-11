package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.transaction.application.service.VirtualAccountService;
import id.payu.transaction.interfaces.dto.CreateVirtualAccountRequest;
import id.payu.transaction.interfaces.dto.VaCallbackRequest;
import id.payu.transaction.interfaces.dto.VirtualAccountResponse;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of VirtualAccountController
 * (transaction-service). No prior controller test exists (service layer in
 * VirtualAccountServiceTest).
 *
 * <p>Extends the SHARED api-commons BaseController: ok = 200 success
 * envelope, created(data, location) = 201 + Location built from the
 * RETURNED response id. bankCallback null-callback NPE at the log line is
 * deliberately NOT pinned (HTTP-unreachable: @Valid @RequestBody rejects
 * missing/invalid bodies before method entry). BYPASSED: @PreAuthorize,
 * @Audited, @Valid, @Idempotent aspect, path binding.
 */
class VirtualAccountControllerTest {

    private VirtualAccountController controller;
    private VirtualAccountService service;

    private static final UUID VA_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        service = mock(VirtualAccountService.class);
        controller = new VirtualAccountController(service);
    }

    private VirtualAccountResponse responseFixture() {
        VirtualAccountResponse response = new VirtualAccountResponse();
        response.setId(VA_ID);
        response.setVaNumber("880800123456");
        return response;
    }

    @Test
    void create201LocationFromReturnedIdCaptorSameRequest() {
        CreateVirtualAccountRequest request = new CreateVirtualAccountRequest();
        VirtualAccountResponse created = responseFixture();
        when(service.createVirtualAccount(any())).thenReturn(created);

        ResponseEntity<ApiResponse<VirtualAccountResponse>> r = controller.create(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/payments/va/" + VA_ID, r.getHeaders().getLocation().getPath());
        assertTrue(r.getBody().isSuccess());
        assertSame(created, r.getBody().getData());
        ArgumentCaptor<CreateVirtualAccountRequest> captor =
                ArgumentCaptor.forClass(CreateVirtualAccountRequest.class);
        verify(service).createVirtualAccount(captor.capture());
        assertSame(request, captor.getValue());
    }

    @Test
    void getByIdCaptorOkAssertSame() {
        VirtualAccountResponse response = responseFixture();
        when(service.getById(VA_ID)).thenReturn(response);

        ResponseEntity<ApiResponse<VirtualAccountResponse>> r = controller.getById(VA_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(response, r.getBody().getData());
        verify(service).getById(VA_ID);
    }

    @Test
    void getByNumberCaptorVerbatim() {
        VirtualAccountResponse response = responseFixture();
        when(service.getByVaNumber("880800123456")).thenReturn(response);

        ResponseEntity<ApiResponse<VirtualAccountResponse>> r = controller.getByNumber("880800123456");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(response, r.getBody().getData());
        verify(service).getByVaNumber("880800123456");
    }

    @Test
    void bankCallbackCaptorSameRequestOk() {
        VaCallbackRequest callback = new VaCallbackRequest();
        callback.setVaNumber("880800123456");
        callback.setAmount(new BigDecimal("75000.00"));
        VirtualAccountResponse response = responseFixture();
        when(service.handleBankCallback(any())).thenReturn(response);

        ResponseEntity<ApiResponse<VirtualAccountResponse>> r = controller.bankCallback(callback);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(response, r.getBody().getData());
        ArgumentCaptor<VaCallbackRequest> captor = ArgumentCaptor.forClass(VaCallbackRequest.class);
        verify(service).handleBankCallback(captor.capture());
        assertSame(callback, captor.getValue());
    }

    @Test
    void useCaseExceptionPropagatesSameInstanceCreate() {
        RuntimeException boom = new RuntimeException("duplicate external id");
        doThrow(boom).when(service).createVirtualAccount(any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.create(new CreateVirtualAccountRequest()));
        assertSame(boom, thrown);
    }
}
