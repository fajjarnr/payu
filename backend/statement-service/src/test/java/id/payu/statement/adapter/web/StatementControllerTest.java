package id.payu.statement.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.api.common.response.PaginationInfo;
import id.payu.statement.application.service.ReceiptService;
import id.payu.statement.application.service.StatementService;
import id.payu.statement.domain.entity.StatementStatus;
import id.payu.statement.interfaces.dto.ReceiptGenerationRequest;
import id.payu.statement.interfaces.dto.ReceiptResponse;
import id.payu.statement.interfaces.dto.StatementGenerationRequest;
import id.payu.statement.interfaces.dto.StatementPageResponse;
import id.payu.statement.interfaces.dto.StatementResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Characterization of StatementController (statement-service).
 *
 * <p>Plain instantiation with manual mocks; identity arrives as a method
 * {@link Authentication} parameter and is cast to Jwt inline at ten
 * copy-pasted sites (no SecurityContext, no claim fallback — subject only).
 * Bypassed: @PreAuthorize roles, @Valid, @PageableDefault binding, @Async
 * and circuit-breaker fallbacks on the services, StatementExceptionHandler
 * (service exceptions propagate raw out of this controller).
 *
 * <p>Pinned quirks: generate endpoints MUTATE the request's customerId to
 * the JWT subject before the service call (proven at invocation time via
 * doAnswer capture, preset competing value overwritten); the generate
 * response builder carries ONLY customerId+GENERATING (regenerate carries
 * id+GENERATING with customerId null — asymmetry); latest/by-transaction
 * Optional-empty returns a RAW empty-body 404 (no envelope); downloads set
 * form-data disposition filenames and pass the byte[] instance through; a
 * null PDF body is EXCLUDED as unreachable (real services throw on every
 * failure branch). Cast failures (null Authentication -> NPE, non-Jwt
 * principal -> ClassCastException) and null-subject passthrough are pinned
 * per site (loop-114 precedent for copy-pasted auth chains).
 */
class StatementControllerTest {

    private static final UUID STATEMENT_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID RECEIPT_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final String SUBJECT = "customer-42";

    private record Harness(StatementController controller, StatementService statements, ReceiptService receipts) {
    }

    private Harness harness() {
        StatementService statements = mock(StatementService.class);
        ReceiptService receipts = mock(ReceiptService.class);
        return new Harness(new StatementController(statements, receipts), statements, receipts);
    }

    private Jwt jwt(String subject) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value")
                .header("alg", "none")
                .claim("iss", "https://idp.example/payu");
        if (subject != null) {
            builder.subject(subject);
        }
        return builder.build();
    }

    private Authentication auth(Jwt jwt) {
        return new UsernamePasswordAuthenticationToken(jwt, null, List.of());
    }

    private StatementResponse statementFixture() {
        return StatementResponse.builder()
                .id(STATEMENT_ID)
                .customerId(SUBJECT)
                .accountNumber("acc-001")
                .statementPeriod(LocalDate.of(2026, 2, 1))
                .openingBalance(new BigDecimal("1000.00"))
                .closingBalance(new BigDecimal("2500.00"))
                .totalCredits(new BigDecimal("2000.00"))
                .totalDebits(new BigDecimal("500.00"))
                .transactionCount(17)
                .status(StatementStatus.COMPLETED)
                .generatedAt(LocalDateTime.of(2026, 3, 1, 6, 0))
                .createdAt(LocalDateTime.of(2026, 3, 1, 6, 0))
                .build();
    }

    // ---------- per-site auth failure table ----------

    @Test
    void nullAuthenticationNpesAtEveryCastSiteServiceNever() {
        // generate
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> {
                StatementGenerationRequest req = new StatementGenerationRequest();
                h.controller().generateStatement(req, null);
            });
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // get statement
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> h.controller().getStatement(STATEMENT_ID, null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // list
        {
            Harness h = harness();
            assertThrows(NullPointerException.class,
                    () -> h.controller().listStatements(PageRequest.of(0, 12), null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // latest
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> h.controller().getLatestStatement(null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // download statement
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> h.controller().downloadStatement(STATEMENT_ID, null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // generate receipt
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> {
                ReceiptGenerationRequest req = new ReceiptGenerationRequest();
                h.controller().generateReceipt(req, null);
            });
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // get receipt
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> h.controller().getReceipt(RECEIPT_ID, null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // get receipt by transaction
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> h.controller().getReceiptByTransaction("TX-1", null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // download receipt
        {
            Harness h = harness();
            assertThrows(NullPointerException.class, () -> h.controller().downloadReceipt(RECEIPT_ID, null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        // download receipt by transaction
        {
            Harness h = harness();
            assertThrows(NullPointerException.class,
                    () -> h.controller().downloadReceiptByTransaction("TX-1", null));
            verifyNoInteractions(h.statements(), h.receipts());
        }
    }

    @Test
    void stringPrincipalClassCastAtEverySiteServiceNever() {
        Authentication stringAuth = new UsernamePasswordAuthenticationToken("plain-string", null, List.of());
        {
            Harness h = harness();
            assertThrows(ClassCastException.class, () -> {
                StatementGenerationRequest req = new StatementGenerationRequest();
                h.controller().generateStatement(req, stringAuth);
            });
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class, () -> h.controller().getStatement(STATEMENT_ID, stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class,
                    () -> h.controller().listStatements(PageRequest.of(0, 12), stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class, () -> h.controller().getLatestStatement(stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class,
                    () -> h.controller().downloadStatement(STATEMENT_ID, stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class, () -> {
                ReceiptGenerationRequest req = new ReceiptGenerationRequest();
                h.controller().generateReceipt(req, stringAuth);
            });
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class, () -> h.controller().getReceipt(RECEIPT_ID, stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class,
                    () -> h.controller().getReceiptByTransaction("TX-1", stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class, () -> h.controller().downloadReceipt(RECEIPT_ID, stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
        {
            Harness h = harness();
            assertThrows(ClassCastException.class,
                    () -> h.controller().downloadReceiptByTransaction("TX-1", stringAuth));
            verifyNoInteractions(h.statements(), h.receipts());
        }
    }

    @Test
    void noSubjectJwtPassesNullCustomerIdToServices() {
        // generate: mutation overwrites preset to null before service reads it
        {
            Harness h = harness();
            StatementGenerationRequest req = new StatementGenerationRequest();
            req.setCustomerId("preset-other");
            String[] seenAtCall = new String[1];
            doAnswer(inv -> {
                seenAtCall[0] = ((StatementGenerationRequest) inv.getArgument(0)).getCustomerId();
                return null;
            }).when(h.statements()).generateStatement(any());
            h.controller().generateStatement(req, auth(jwt(null)));
            assertNull(seenAtCall[0]);
            verify(h.statements()).generateStatement(org.mockito.ArgumentMatchers.same(req));
        }
        // get: null customerId reaches service verbatim
        {
            Harness h = harness();
            StatementResponse fixture = statementFixture();
            when(h.statements().getStatement(STATEMENT_ID, null)).thenReturn(fixture);
            h.controller().getStatement(STATEMENT_ID, auth(jwt(null)));
            verify(h.statements()).getStatement(STATEMENT_ID, null);
        }
        // latest: null customerId captor
        {
            Harness h = harness();
            when(h.statements().getLatestStatement(null)).thenReturn(Optional.of(statementFixture()));
            h.controller().getLatestStatement(auth(jwt(null)));
            verify(h.statements()).getLatestStatement(null);
        }
    }

    // ---------- generate statement ----------

    @Test
    void generateMutatesCustomerIdBeforeService202BuilderOnlyBody() {
        Harness h = harness();
        StatementGenerationRequest req = new StatementGenerationRequest();
        req.setCustomerId("preset-other");
        String[] seenAtCall = new String[1];
        doAnswer(inv -> {
            seenAtCall[0] = ((StatementGenerationRequest) inv.getArgument(0)).getCustomerId();
            return null;
        }).when(h.statements()).generateStatement(any());

        ResponseEntity<ApiResponse<StatementResponse>> r =
                h.controller().generateStatement(req, auth(jwt(SUBJECT)));

        assertEquals(SUBJECT, seenAtCall[0]);
        assertEquals(SUBJECT, req.getCustomerId());
        verify(h.statements()).generateStatement(org.mockito.ArgumentMatchers.same(req));
        assertEquals(HttpStatus.ACCEPTED, r.getStatusCode());
        StatementResponse body = r.getBody().getData();
        assertEquals(SUBJECT, body.getCustomerId());
        assertEquals(StatementStatus.GENERATING, body.getStatus());
        assertNull(body.getId());
        assertNull(body.getAccountNumber());
        assertNull(body.getClosingBalance());
    }

    @Test
    void regenerateNoAuth202IdPlusGeneratingCustomerNull() {
        Harness h = harness();

        ResponseEntity<ApiResponse<StatementResponse>> r = h.controller().regenerateStatement(STATEMENT_ID);

        assertEquals(HttpStatus.ACCEPTED, r.getStatusCode());
        assertEquals(STATEMENT_ID, r.getBody().getData().getId());
        assertEquals(StatementStatus.GENERATING, r.getBody().getData().getStatus());
        assertNull(r.getBody().getData().getCustomerId());
        verify(h.statements()).regenerateStatement(STATEMENT_ID);
    }

    // ---------- reads ----------

    @Test
    void getStatementSameInstanceArgsVerified() {
        Harness h = harness();
        StatementResponse fixture = statementFixture();
        when(h.statements().getStatement(STATEMENT_ID, SUBJECT)).thenReturn(fixture);

        ResponseEntity<ApiResponse<StatementResponse>> r =
                h.controller().getStatement(STATEMENT_ID, auth(jwt(SUBJECT)));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(fixture, r.getBody().getData());
        verify(h.statements()).getStatement(STATEMENT_ID, SUBJECT);
    }

    @Test
    void listStatementsDiscriminatingPageAndPaginationFromPageMetadata() {
        Harness h = harness();
        StatementResponse s1 = statementFixture();
        StatementResponse s2 = statementFixture();
        Pageable pageable = PageRequest.of(1, 12);
        org.springframework.data.domain.Page<StatementResponse> page =
                new PageImpl<>(List.of(s1, s2), pageable, 25);
        when(h.statements().listStatements(SUBJECT, pageable)).thenReturn(page);

        ResponseEntity<ApiResponse<StatementPageResponse>> r =
                h.controller().listStatements(pageable, auth(jwt(SUBJECT)));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(h.statements()).listStatements(eq(SUBJECT), org.mockito.ArgumentMatchers.same(pageable));
        StatementPageResponse dto = r.getBody().getData();
        assertEquals(page.getContent(), dto.content());
        assertSame(s1, dto.content().get(0));
        assertSame(s2, dto.content().get(1));
        assertEquals(25, dto.totalElements());
        assertEquals(3, dto.totalPages());
        assertEquals(12, dto.size());
        assertEquals(1, dto.number());
        assertFalse(dto.first());
        assertFalse(dto.last());
        PaginationInfo pagination = r.getBody().getPagination();
        assertEquals(1, pagination.getPage());
        assertEquals(12, pagination.getSize());
        assertEquals(25, pagination.getTotalElements());
        assertEquals(3, pagination.getTotalPages());
        assertTrue(pagination.isHasNext());
        assertTrue(pagination.isHasPrevious());
    }

    @Test
    void listStatementsEmptyPageZeroTotals() {
        Harness h = harness();
        Pageable pageable = PageRequest.of(0, 12);
        when(h.statements().listStatements(SUBJECT, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        StatementPageResponse dto = h.controller().listStatements(pageable, auth(jwt(SUBJECT)))
                .getBody().getData();

        assertEquals(0, dto.totalElements());
        assertEquals(0, dto.totalPages());
        assertTrue(dto.first());
        assertTrue(dto.last());
    }

    @Test
    void latestPresentSameAbsentRawEmpty404() {
        Harness h = harness();
        StatementResponse fixture = statementFixture();
        when(h.statements().getLatestStatement(SUBJECT)).thenReturn(Optional.of(fixture));

        ResponseEntity<ApiResponse<StatementResponse>> present =
                h.controller().getLatestStatement(auth(jwt(SUBJECT)));
        assertEquals(HttpStatus.OK, present.getStatusCode());
        assertSame(fixture, present.getBody().getData());

        when(h.statements().getLatestStatement(SUBJECT)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<StatementResponse>> absent =
                h.controller().getLatestStatement(auth(jwt(SUBJECT)));
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    // ---------- downloads ----------

    @Test
    void downloadStatementHeadersFilenameAndSameBytes() {
        Harness h = harness();
        byte[] pdf = {1, 2, 3};
        when(h.statements().getStatementPdf(STATEMENT_ID, SUBJECT)).thenReturn(pdf);

        ResponseEntity<byte[]> r = h.controller().downloadStatement(STATEMENT_ID, auth(jwt(SUBJECT)));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(MediaType.APPLICATION_PDF, r.getHeaders().getContentType());
        assertEquals("form-data", r.getHeaders().getContentDisposition().getType());
        assertEquals("statement_" + STATEMENT_ID + ".pdf", r.getHeaders().getContentDisposition().getFilename());
        assertSame(pdf, r.getBody());
        verify(h.statements()).getStatementPdf(STATEMENT_ID, SUBJECT);
    }

    @Test
    void downloadReceiptByIdAndByTransactionFilenamesAndArgs() {
        Harness h = harness();
        byte[] pdf = {9, 9};
        when(h.receipts().generatePdf(RECEIPT_ID, SUBJECT)).thenReturn(pdf);
        when(h.receipts().generatePdfByTransactionId("TX-77", SUBJECT)).thenReturn(pdf);

        ResponseEntity<byte[]> byId = h.controller().downloadReceipt(RECEIPT_ID, auth(jwt(SUBJECT)));
        assertEquals("form-data", byId.getHeaders().getContentDisposition().getType());
        assertEquals("receipt_" + RECEIPT_ID + ".pdf", byId.getHeaders().getContentDisposition().getFilename());
        assertEquals(MediaType.APPLICATION_PDF, byId.getHeaders().getContentType());
        assertSame(pdf, byId.getBody());

        ResponseEntity<byte[]> byTx = h.controller().downloadReceiptByTransaction("TX-77", auth(jwt(SUBJECT)));
        assertEquals("form-data", byTx.getHeaders().getContentDisposition().getType());
        assertEquals(MediaType.APPLICATION_PDF, byTx.getHeaders().getContentType());
        assertEquals("receipt_TX-77.pdf", byTx.getHeaders().getContentDisposition().getFilename());
        assertSame(pdf, byTx.getBody());
        verify(h.receipts()).generatePdf(RECEIPT_ID, SUBJECT);
        verify(h.receipts()).generatePdfByTransactionId("TX-77", SUBJECT);
    }

    // ---------- receipts ----------

    @Test
    void generateReceiptMutatesCustomerIdBeforeServiceSameInstance() {
        Harness h = harness();
        ReceiptGenerationRequest req = new ReceiptGenerationRequest();
        req.setCustomerId("preset-other");
        ReceiptResponse serviceResponse = mock(ReceiptResponse.class);
        String[] seenAtCall = new String[1];
        doAnswer(inv -> {
            seenAtCall[0] = ((ReceiptGenerationRequest) inv.getArgument(0)).getCustomerId();
            return serviceResponse;
        }).when(h.receipts()).generateReceipt(any());

        ResponseEntity<ApiResponse<ReceiptResponse>> r =
                h.controller().generateReceipt(req, auth(jwt(SUBJECT)));

        assertEquals(SUBJECT, seenAtCall[0]);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(serviceResponse, r.getBody().getData());
        verify(h.receipts()).generateReceipt(org.mockito.ArgumentMatchers.same(req));
    }

    @Test
    void getReceiptSameInstanceArgsVerified() {
        Harness h = harness();
        ReceiptResponse fixture = mock(ReceiptResponse.class);
        when(h.receipts().getReceipt(RECEIPT_ID, SUBJECT)).thenReturn(fixture);

        ResponseEntity<ApiResponse<ReceiptResponse>> r =
                h.controller().getReceipt(RECEIPT_ID, auth(jwt(SUBJECT)));

        assertSame(fixture, r.getBody().getData());
        verify(h.receipts()).getReceipt(RECEIPT_ID, SUBJECT);
    }

    @Test
    void getReceiptByTransactionPresentAndRawEmpty404() {
        Harness h = harness();
        ReceiptResponse fixture = mock(ReceiptResponse.class);
        when(h.receipts().getReceiptByTransactionId("TX-77", SUBJECT)).thenReturn(Optional.of(fixture));

        ResponseEntity<ApiResponse<ReceiptResponse>> present =
                h.controller().getReceiptByTransaction("TX-77", auth(jwt(SUBJECT)));
        assertEquals(HttpStatus.OK, present.getStatusCode());
        assertSame(fixture, present.getBody().getData());

        when(h.receipts().getReceiptByTransactionId("TX-77", SUBJECT)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<ReceiptResponse>> absent =
                h.controller().getReceiptByTransaction("TX-77", auth(jwt(SUBJECT)));
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }
}
