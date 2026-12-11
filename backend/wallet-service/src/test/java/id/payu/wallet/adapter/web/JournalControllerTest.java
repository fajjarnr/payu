package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.domain.model.EntryType;
import id.payu.wallet.domain.model.JournalEntry;
import id.payu.wallet.domain.model.LedgerEntry;
import id.payu.wallet.domain.port.in.JournalUseCase;
import id.payu.wallet.interfaces.dto.CreateJournalRequest;
import id.payu.wallet.interfaces.dto.TrialBalanceResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of JournalController (wallet-service).
 *
 * <p>No prior Journal controller test exists. MetaInfo requestId is random
 * ("req-" prefix only is pinned). BYPASSED and NOT claimed: @Idempotent
 * aspect, @PreAuthorize, @Valid, @RequestParam/@DateTimeFormat binding.
 * LedgerEntry has no equals/hashCode — captor assertions are field-by-field.
 * Journal create returns ok() (200), NOT created() — pinned as-is.
 */
class JournalControllerTest {

    private JournalController controller;
    private JournalUseCase useCase;

    private static final UUID JOURNAL_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(JournalUseCase.class);
        controller = new JournalController(useCase);
    }

    private JournalEntry journalFixture() {
        JournalEntry journal = new JournalEntry();
        journal.setId(JOURNAL_ID);
        return journal;
    }

    private CreateJournalRequest.JournalLedgerEntryRequest entryRequest(String accountId, String coaCode, String entryType,
                                                   String amount, String currency) {
        return new CreateJournalRequest.JournalLedgerEntryRequest(accountId, coaCode, entryType, new BigDecimal(amount), currency);
    }

    private CreateJournalRequest createRequest(List<CreateJournalRequest.JournalLedgerEntryRequest> entries) {
        return new CreateJournalRequest("settlement posting", "SETTLEMENT", "ref-42", entries);
    }

    @Test
    void createHappy200CaptorEntriesFieldByFieldAndSystemLiteral() {
        CreateJournalRequest request = createRequest(List.of(
                entryRequest("acct-debit-1", "1100", "DEBIT", "100000.00", null),
                entryRequest("acct-credit-2", "2100", "CREDIT", "100000.00", "USD")));
        JournalEntry journal = journalFixture();
        when(useCase.createAndPostJournal(eq("settlement posting"), eq("SETTLEMENT"), eq("ref-42"),
                any(), eq("SYSTEM"))).thenReturn(journal);

        LocalDateTime before = LocalDateTime.now();
        ResponseEntity<ApiResponse<JournalEntry>> r = controller.createJournal(request);
        LocalDateTime after = LocalDateTime.now();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(journal, r.getBody().getData());

        ArgumentCaptor<List<LedgerEntry>> captor = ArgumentCaptor.forClass(List.class);
        verify(useCase).createAndPostJournal(eq("settlement posting"), eq("SETTLEMENT"), eq("ref-42"),
                captor.capture(), eq("SYSTEM"));
        List<LedgerEntry> entries = captor.getValue();
        assertEquals(2, entries.size());

        LedgerEntry first = entries.get(0);
        assertNotNull(first.getId());
        assertNotEquals(entries.get(1).getId(), first.getId());
        assertEquals("acct-debit-1", first.getAccountId());
        assertEquals("1100", first.getCoaCode());
        assertEquals(EntryType.DEBIT, first.getEntryType());
        assertEquals(new BigDecimal("100000.00"), first.getAmount());
        assertEquals("IDR", first.getCurrency());
        assertEquals(BigDecimal.ZERO, first.getBalanceAfter());
        assertNull(first.getTransactionId());
        assertNull(first.getJournalEntryId());
        assertNull(first.getReferenceType());
        assertNull(first.getReferenceId());
        assertTrue(!first.getCreatedAt().isBefore(before) && !first.getCreatedAt().isAfter(after));

        LedgerEntry second = entries.get(1);
        assertEquals("acct-credit-2", second.getAccountId());
        assertEquals("2100", second.getCoaCode());
        assertEquals(EntryType.CREDIT, second.getEntryType());
        assertEquals("USD", second.getCurrency());
        assertEquals(BigDecimal.ZERO, second.getBalanceAfter());
    }

    @Test
    void createBlankCurrencyPassesVerbatimPerEntry() {
        CreateJournalRequest request = createRequest(List.of(
                entryRequest("acct-1", "1100", "DEBIT", "5000.00", "")));
        when(useCase.createAndPostJournal(any(), any(), any(), any(), eq("SYSTEM")))
                .thenReturn(journalFixture());

        controller.createJournal(request);

        ArgumentCaptor<List<LedgerEntry>> captor = ArgumentCaptor.forClass(List.class);
        verify(useCase).createAndPostJournal(any(), any(), any(), captor.capture(), eq("SYSTEM"));
        assertEquals("", captor.getValue().get(0).getCurrency());
    }

    @Test
    void createInvalidEntryTypeIAEBeforeUseCase() {
        CreateJournalRequest request = createRequest(List.of(
                entryRequest("acct-1", "1100", "bogus", "5000.00", null)));

        assertThrows(IllegalArgumentException.class, () -> controller.createJournal(request));
        verifyNoInteractions(useCase);
    }

    @Test
    void createLowercaseEntryTypeIAEBeforeUseCase() {
        CreateJournalRequest request = createRequest(List.of(
                entryRequest("acct-1", "1100", "debit", "5000.00", null)));

        assertThrows(IllegalArgumentException.class, () -> controller.createJournal(request));
        verifyNoInteractions(useCase);
    }

    @Test
    void createNullEntryTypeNPEBeforeUseCase() {
        CreateJournalRequest request = createRequest(List.of(
                entryRequest("acct-1", "1100", null, "5000.00", null)));

        assertThrows(NullPointerException.class, () -> controller.createJournal(request));
        verifyNoInteractions(useCase);
    }

    @Test
    void createNullEntriesNPEAtLogLineBeforeUseCase() {
        CreateJournalRequest request = createRequest(null);

        assertThrows(NullPointerException.class, () -> controller.createJournal(request));
        verifyNoInteractions(useCase);
    }

    @Test
    void createEmptyEntriesPassthroughEmptyList() {
        when(useCase.createAndPostJournal(any(), any(), any(), any(), eq("SYSTEM")))
                .thenReturn(journalFixture());

        controller.createJournal(createRequest(List.of()));

        ArgumentCaptor<List<LedgerEntry>> captor = ArgumentCaptor.forClass(List.class);
        verify(useCase).createAndPostJournal(any(), any(), any(), captor.capture(), eq("SYSTEM"));
        assertEquals(0, captor.getValue().size());
    }

    @Test
    void createExceptionPropagatesSameInstance() {
        CreateJournalRequest request = createRequest(List.of(
                entryRequest("acct-1", "1100", "DEBIT", "5000.00", null)));
        RuntimeException boom = new RuntimeException("unbalanced");
        doThrow(boom).when(useCase).createAndPostJournal(any(), any(), any(), any(), any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.createJournal(request));
        assertSame(boom, thrown);
    }

    @Test
    void getJournalCaptorAssertSameData() {
        JournalEntry journal = journalFixture();
        when(useCase.getJournal(JOURNAL_ID)).thenReturn(journal);

        ResponseEntity<ApiResponse<JournalEntry>> r = controller.getJournal(JOURNAL_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(journal, r.getBody().getData());
        verify(useCase).getJournal(JOURNAL_ID);
    }

    private TrialBalanceResponse trialFixture() {
        TrialBalanceResponse response = new TrialBalanceResponse();
        response.setReportDate(LocalDate.of(2026, 3, 1));
        return response;
    }

    @Test
    void trialBothDatesUsesRangedOverload() {
        TrialBalanceResponse ranged = trialFixture();
        TrialBalanceResponse noArg = trialFixture();
        LocalDate from = LocalDate.of(2026, 3, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);
        when(useCase.getTrialBalance(from, to)).thenReturn(ranged);
        when(useCase.getTrialBalance()).thenReturn(noArg);

        ResponseEntity<ApiResponse<TrialBalanceResponse>> r = controller.getTrialBalance(from, to);

        assertEquals(HttpStatus.OK, r.getStatusCode());

        assertSame(ranged, r.getBody().getData());
        verify(useCase).getTrialBalance(from, to);
        verify(useCase, never()).getTrialBalance();
    }

    @Test
    void trialFromOnlyUsesNoArgOverload() {
        TrialBalanceResponse ranged = trialFixture();
        TrialBalanceResponse noArg = trialFixture();
        when(useCase.getTrialBalance()).thenReturn(noArg);

        ResponseEntity<ApiResponse<TrialBalanceResponse>> r =
                controller.getTrialBalance(LocalDate.of(2026, 3, 1), null);

        assertEquals(HttpStatus.OK, r.getStatusCode());

        assertSame(noArg, r.getBody().getData());
        verify(useCase).getTrialBalance();
        verify(useCase, never()).getTrialBalance(any(), any());
    }

    @Test
    void trialToOnlyUsesNoArgOverload() {
        TrialBalanceResponse noArg = trialFixture();
        when(useCase.getTrialBalance()).thenReturn(noArg);

        ResponseEntity<ApiResponse<TrialBalanceResponse>> r =
                controller.getTrialBalance(null, LocalDate.of(2026, 3, 31));

        assertEquals(HttpStatus.OK, r.getStatusCode());

        assertSame(noArg, r.getBody().getData());
        verify(useCase).getTrialBalance();
        verify(useCase, never()).getTrialBalance(any(), any());
    }

    @Test
    void trialNeitherUsesNoArgOverload() {
        TrialBalanceResponse noArg = trialFixture();
        when(useCase.getTrialBalance()).thenReturn(noArg);

        ResponseEntity<ApiResponse<TrialBalanceResponse>> r = controller.getTrialBalance(null, null);

        assertEquals(HttpStatus.OK, r.getStatusCode());

        assertSame(noArg, r.getBody().getData());
        verify(useCase).getTrialBalance();
        verify(useCase, never()).getTrialBalance(any(), any());
    }
}
