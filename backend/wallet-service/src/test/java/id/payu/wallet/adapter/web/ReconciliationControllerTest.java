package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.domain.model.EntryType;
import id.payu.wallet.domain.model.LedgerEntry;
import id.payu.wallet.domain.port.out.JournalPersistencePort;
import id.payu.wallet.interfaces.dto.LedgerMovementRequest;
import id.payu.wallet.interfaces.dto.LedgerMovementResponse;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Plain-instantiation characterization of ReconciliationController
 * (wallet-service). No prior controller test exists.
 *
 * <p>Trust gate runs BEFORE any request dereference and compares the JWT
 * "azp" claim to the constructor-injected trusted client id (sentinel value
 * here, proving the field rather than a hardcoded literal; the @Value
 * default "payu-backend" cell is deliberately not pinned). A null trusted
 * id would NPE on the Jwt path only — unreachable via @Value default, not
 * pinned. LedgerMovementResponse.from guards entryType==null -> null field
 * (pinned via second element). BYPASSED: @Valid (@NotEmpty/@Size on the
 * request record never fires), @RequestBody binding, @Value injection.
 * SecurityContext cleared before AND after each test.
 */
class ReconciliationControllerTest {

    private static final String TRUSTED = "svc-trusted";

    private ReconciliationController controller;
    private JournalPersistencePort port;

    @BeforeEach
    void setUp() {
        port = mock(JournalPersistencePort.class);
        controller = new ReconciliationController(port, TRUSTED);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void setJwtAzp(String azp) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value").header("alg", "none")
                .claim("iss", "https://idp.example/payu");
        if (azp != null) {
            builder.claim("azp", azp);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(builder.build()));
    }

    private void assertDenied(Runnable call) {
        AccessDeniedException thrown = assertThrows(AccessDeniedException.class, call::run);
        assertEquals("Only trusted services may query ledger movements", thrown.getMessage());
        verifyNoInteractions(port);
    }

    @Test
    void trustedMovementsMappedFieldByFieldCaptorRefs() {
        setJwtAzp(TRUSTED);
        LedgerEntry first = LedgerEntry.builder()
                .accountId("acct-1").referenceId("ref-1").referenceType("SNAP")
                .entryType(EntryType.DEBIT).amount(new BigDecimal("1000.00"))
                .balanceAfter(new BigDecimal("9000.00")).build();
        LedgerEntry second = LedgerEntry.builder()
                .accountId("acct-2").referenceId("ref-2").referenceType("REFUND")
                .amount(new BigDecimal("2000.00")).balanceAfter(new BigDecimal("7000.00")).build();
        List<String> refs = List.of("ref-1", "ref-2");
        when(port.findLedgerEntriesByReferenceIds(refs)).thenReturn(List.of(first, second));

        ResponseEntity<ApiResponse<List<LedgerMovementResponse>>> r =
                controller.ledgerMovements(new LedgerMovementRequest(refs));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        List<LedgerMovementResponse> data = r.getBody().getData();
        assertEquals(2, data.size());
        assertEquals("acct-1", data.get(0).accountId());
        assertEquals("ref-1", data.get(0).referenceId());
        assertEquals("SNAP", data.get(0).referenceType());
        assertEquals("DEBIT", data.get(0).entryType());
        assertEquals(new BigDecimal("1000.00"), data.get(0).amount());
        assertEquals(new BigDecimal("9000.00"), data.get(0).balanceAfter());
        assertEquals("acct-2", data.get(1).accountId());
        assertNull(data.get(1).entryType());
        ArgumentCaptor<List<String>> captor = ArgumentCaptor.forClass(List.class);
        verify(port).findLedgerEntriesByReferenceIds(captor.capture());
        assertEquals(refs, captor.getValue());
    }

    @Test
    void trustedEmptyPortResultOkEmpty() {
        setJwtAzp(TRUSTED);
        when(port.findLedgerEntriesByReferenceIds(List.of("ref-x"))).thenReturn(List.of());

        ResponseEntity<ApiResponse<List<LedgerMovementResponse>>> r =
                controller.ledgerMovements(new LedgerMovementRequest(List.of("ref-x")));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(0, r.getBody().getData().size());
    }

    @Test
    void noAuthDeniedBeforePort() {
        assertDenied(() -> controller.ledgerMovements(new LedgerMovementRequest(List.of("ref-1"))));
    }

    @Test
    void stringPrincipalDeniedBeforePort() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("someone", null));
        assertDenied(() -> controller.ledgerMovements(new LedgerMovementRequest(List.of("ref-1"))));
    }

    @Test
    void azpMissingDeniedBeforePort() {
        setJwtAzp(null);
        assertDenied(() -> controller.ledgerMovements(new LedgerMovementRequest(List.of("ref-1"))));
    }

    @Test
    void azpCaseMismatchDeniedBeforePort() {
        setJwtAzp("SVC-TRUSTED");
        assertDenied(() -> controller.ledgerMovements(new LedgerMovementRequest(List.of("ref-1"))));
    }

    @Test
    void azpWrongValueDeniedBeforePort() {
        setJwtAzp("svc-other");
        assertDenied(() -> controller.ledgerMovements(new LedgerMovementRequest(List.of("ref-1"))));
    }

    @Test
    void untrustedNullRequestAccessDeniedWinsOverNPE() {
        // gate executes before request dereference: AccessDenied, not NPE
        assertDenied(() -> controller.ledgerMovements(null));
    }
}
