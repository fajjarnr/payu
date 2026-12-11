package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.port.out.TransactionPersistencePort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of TransferStatusController
 * (transaction-service). No prior behavioral coverage exists (only a
 * reflection existence check in ReconciliationSchedulerTest).
 *
 * <p>Raw HashMap bodies (no envelope, no BaseController). The controller has
 * NO @PreAuthorize/@SecurityRequirement — authorization absence is stated,
 * not claimed as coverage. Amount subtleties pinned per TransactionEntity
 * semantics: getAmount() returns the Money field if set, else RECONSTRUCTS
 * Money from amountValue+currencyCode (scale-4), else null -> raw
 * amountValue fallback in the controller. Null createdAt cell is a
 * plain-fixture-only pin (column nullable=false in production). Excluded per
 * design gate: null status/id NPEs (nullable=false/@GeneratedValue columns),
 * null/multi-element port lists (unique-column adapter yields size 0/1),
 * port exception propagation. Null referenceNo excluded (required binding).
 */
class TransferStatusControllerTest {

    private TransferStatusController controller;
    private TransactionPersistencePort port;

    private static final UUID TX_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final Instant CREATED = Instant.parse("2026-03-01T08:00:00Z");

    @BeforeEach
    void setUp() {
        port = mock(TransactionPersistencePort.class);
        controller = new TransferStatusController(port);
    }

    private TransactionEntity entityFixture(TransactionStatus status) {
        TransactionEntity tx = new TransactionEntity();
        tx.setId(TX_ID);
        tx.setReferenceNumber("REQ-ENTITY");
        tx.setStatus(status);
        tx.setCreatedAt(CREATED);
        return tx;
    }

    @Test
    void absent404ExactThreeEntryMapAndCaptor() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        when(port.findByReferenceNumber(captor.capture())).thenReturn(List.of());

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("REQ-MISSING");

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals(3, r.getBody().size());
        assertEquals("REQ-MISSING", r.getBody().get("referenceNo"));
        assertEquals("03", r.getBody().get("latestTransactionStatus"));
        assertEquals("NOT_FOUND", r.getBody().get("transactionStatus"));
        assertEquals("REQ-MISSING", captor.getValue());
    }

    @Test
    void presentCompetingReferenceEntityWinsMoneyPrecedence() {
        TransactionEntity tx = entityFixture(TransactionStatus.COMPLETED);
        tx.setAmount(Money.of(new BigDecimal("100"), "IDR"));
        tx.setAmountValue(new BigDecimal("999"));
        when(port.findByReferenceNumber("REQ-REQ")).thenReturn(List.of(tx));

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("REQ-REQ");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(6, r.getBody().size());
        assertEquals("REQ-ENTITY", r.getBody().get("referenceNo"));
        assertEquals("3f8a2b6c-1234-4abc-9def-0123456789ab", r.getBody().get("transactionId"));
        assertEquals("00", r.getBody().get("latestTransactionStatus"));
        assertEquals("COMPLETED", r.getBody().get("transactionStatus"));
        assertEquals(new BigDecimal("100.0000"), r.getBody().get("amount"));
        assertEquals("2026-03-01T08:00:00Z", r.getBody().get("createdAt"));
    }

    @Test
    void amountReconstructedFromValueAndCurrencyScale4() {
        TransactionEntity tx = entityFixture(TransactionStatus.PENDING);
        tx.setAmountValue(new BigDecimal("75000.00"));
        tx.setCurrencyCode("IDR");
        when(port.findByReferenceNumber("REQ-REQ")).thenReturn(List.of(tx));

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("REQ-REQ");

        assertEquals(new BigDecimal("75000.0000"), r.getBody().get("amount"));
    }

    @Test
    void amountTrueFallbackRawValueWhenCurrencyNull() {
        TransactionEntity tx = entityFixture(TransactionStatus.PENDING);
        tx.setAmountValue(new BigDecimal("123.45"));
        when(port.findByReferenceNumber("REQ-REQ")).thenReturn(List.of(tx));

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("REQ-REQ");

        assertEquals(new BigDecimal("123.45"), r.getBody().get("amount"));
    }

    @Test
    void amountBothNullContainsKeyWithNullValue() {
        TransactionEntity tx = entityFixture(TransactionStatus.FAILED);
        when(port.findByReferenceNumber("REQ-REQ")).thenReturn(List.of(tx));

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("REQ-REQ");

        assertTrue(r.getBody().containsKey("amount"));
        assertEquals(null, r.getBody().get("amount"));
    }

    @Test
    void createdAtNullPlainFixtureCell() {
        TransactionEntity tx = entityFixture(TransactionStatus.PROCESSING);
        tx.setCreatedAt(null);
        when(port.findByReferenceNumber("REQ-REQ")).thenReturn(List.of(tx));

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("REQ-REQ");

        assertTrue(r.getBody().containsKey("createdAt"));
        assertEquals(null, r.getBody().get("createdAt"));
    }

    @Test
    void snapMappingAllEightConstantsLiteral() {
        Map<TransactionStatus, String> expected = new EnumMap<>(TransactionStatus.class);
        expected.put(TransactionStatus.COMPLETED, "00");
        expected.put(TransactionStatus.PENDING, "01");
        expected.put(TransactionStatus.PROCESSING, "01");
        expected.put(TransactionStatus.VALIDATING, "01");
        expected.put(TransactionStatus.PENDING_COMPLIANCE_REVIEW, "01");
        expected.put(TransactionStatus.PENDING_STEP_UP, "01");
        expected.put(TransactionStatus.FAILED, "03");
        expected.put(TransactionStatus.CANCELLED, "03");
        assertEquals(8, TransactionStatus.values().length);
        for (TransactionStatus status : TransactionStatus.values()) {
            assertTrue(expected.containsKey(status), "unpinned status " + status);
        }

        for (Map.Entry<TransactionStatus, String> e : expected.entrySet()) {
            when(port.findByReferenceNumber("REQ-REQ")).thenReturn(List.of(entityFixture(e.getKey())));
            ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("REQ-REQ");
            assertEquals(HttpStatus.OK, r.getStatusCode(), e.getKey().name());
            assertEquals(e.getValue(), r.getBody().get("latestTransactionStatus"), e.getKey().name());
            assertEquals(e.getKey().name(), r.getBody().get("transactionStatus"));
        }
    }

    @Test
    void blankReferenceNoVerbatimToPortAnd404Body() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        when(port.findByReferenceNumber(captor.capture())).thenReturn(List.of());

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus("");

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("", captor.getValue());
        assertEquals("", r.getBody().get("referenceNo"));
    }

    @Test
    void spaceReferenceNoVerbatimNoTrim() {
        when(port.findByReferenceNumber(" ")).thenReturn(List.of());

        ResponseEntity<Map<String, Object>> r = controller.getTransferStatus(" ");

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals(" ", r.getBody().get("referenceNo"));
        verify(port).findByReferenceNumber(eq(" "));
    }
}
