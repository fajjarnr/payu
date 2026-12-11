package id.payu.wallet.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.wallet.domain.model.AccountCategory;
import id.payu.wallet.domain.model.AccountType;
import id.payu.wallet.domain.model.ChartOfAccount;
import id.payu.wallet.domain.model.EntryType;
import id.payu.wallet.domain.model.JournalEntry;
import id.payu.wallet.domain.model.LedgerEntry;
import id.payu.wallet.domain.model.NormalBalance;
import id.payu.wallet.domain.port.out.JournalPersistencePort;
import id.payu.wallet.interfaces.dto.BalanceSheetResponse;
import id.payu.wallet.interfaces.dto.DailySettlementResponse;
import id.payu.wallet.interfaces.dto.IncomeStatementResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of GeneralLedgerService (wallet-service) aggregation logic.
 *
 * <p>Plain instantiation with a mocked JournalPersistencePort. Declared dead
 * branches (not pinned, unreachable via the persistence adapter):
 * computeBalance's null-normalBalance CREDIT fallback (normal_balance is
 * nullable=false), null entry amounts (nullable=false), the BS switch
 * default and the IS else-if drop (account-type predicates admit exactly
 * the handled types), and a DEBIT entry with both coaCode and accountId null
 * (account_id nullable=false). A null entry TYPE inside a mixed list is
 * pinned once as filter semantics (domain-level only).
 *
 * <p>Pinned semantics: balance-sheet queries always start at
 * 2000-01-01T00:00 through asOf+1day; income-statement and daily ranges are
 * [from, to+1day) / [day, day+1); zero-balance accounts are queried but
 * excluded from lists and totals while negative balances are included;
 * category label falls back to accountType.name() only when category is
 * null; balanced compares assets against liabilities+equity with compareTo;
 * daily settlement picks the FIRST debit/credit entry (coaCode wins over
 * accountId within an entry, "N/A" when none) while totals use the summed
 * journal totals.
 */
class GeneralLedgerServiceTest {

    private GeneralLedgerService service;
    private JournalPersistencePort port;

    @BeforeEach
    void setUp() {
        port = mock(JournalPersistencePort.class);
        service = new GeneralLedgerService(port);
    }

    private ChartOfAccount coa(String code, AccountType type, NormalBalance normal, AccountCategory category) {
        ChartOfAccount coa = new ChartOfAccount();
        coa.setCode(code);
        coa.setName("Name-" + code);
        coa.setAccountType(type);
        coa.setNormalBalance(normal);
        coa.setCategory(category);
        return coa;
    }

    private LedgerEntry entry(EntryType type, String amount) {
        LedgerEntry entry = new LedgerEntry();
        entry.setEntryType(type);
        entry.setAmount(new BigDecimal(amount));
        return entry;
    }

    private LedgerEntry entry(EntryType type, String amount, String coaCode, String accountId) {
        LedgerEntry entry = entry(type, amount);
        entry.setCoaCode(coaCode);
        entry.setAccountId(accountId);
        return entry;
    }

    private void assertGeneratedInWindow(LocalDateTime generatedAt, LocalDateTime before, LocalDateTime after) {
        assertFalse(generatedAt.isBefore(before), "generatedAt before window");
        assertFalse(generatedAt.isAfter(after), "generatedAt after window");
    }

    private static final LocalDate AS_OF = LocalDate.of(2026, 3, 31);

    // ---------- balance sheet ----------

    @Test
    void balanceSheetBalancedBucketsCategoryBranchesAndRangeCaptor() {
        ChartOfAccount asset = coa("1001", AccountType.ASSET, NormalBalance.DEBIT, AccountCategory.BANK_ACCOUNT);
        ChartOfAccount liability = coa("2001", AccountType.LIABILITY, NormalBalance.CREDIT, null);
        ChartOfAccount equity = coa("3001", AccountType.EQUITY, NormalBalance.CREDIT, null);
        ChartOfAccount revenue = coa("4001", AccountType.REVENUE, NormalBalance.CREDIT, null);
        when(port.findAllActiveChartOfAccounts()).thenReturn(List.of(asset, liability, equity, revenue));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("1001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.DEBIT, "1000.00"), entry(EntryType.CREDIT, "200.00")));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("2001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.CREDIT, "500.00"), entry(EntryType.DEBIT, "100.00")));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("3001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.CREDIT, "400.00")));

        LocalDateTime before = LocalDateTime.now();
        BalanceSheetResponse r = service.getBalanceSheet(AS_OF);
        LocalDateTime after = LocalDateTime.now();

        assertEquals(AS_OF, r.getAsOfDate());
        assertEquals(1, r.getAssets().size());
        assertEquals("1001", r.getAssets().get(0).getCoaCode());
        assertEquals("Name-1001", r.getAssets().get(0).getAccountName());
        assertEquals("BANK_ACCOUNT", r.getAssets().get(0).getCategory());
        assertEquals(0, new BigDecimal("800.00").compareTo(r.getAssets().get(0).getBalance()));
        assertEquals("LIABILITY", r.getLiabilities().get(0).getCategory());
        assertEquals(0, new BigDecimal("400.00").compareTo(r.getTotalLiabilities()));
        assertEquals(0, new BigDecimal("400.00").compareTo(r.getTotalEquity()));
        assertEquals(0, new BigDecimal("800.00").compareTo(r.getTotalAssets()));
        assertTrue(r.isBalanced());
        assertGeneratedInWindow(r.getGeneratedAt(), before, after);
        // income-statement account never queried on the balance sheet path
        verify(port, never()).findLedgerEntriesByCoaCodeAndDateRange(eq("4001"), any(), any());

        ArgumentCaptor<LocalDateTime> from = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> to = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(port).findLedgerEntriesByCoaCodeAndDateRange(eq("1001"), from.capture(), to.capture());
        assertEquals(LocalDateTime.of(2000, 1, 1, 0, 0), from.getValue());
        assertEquals(AS_OF.plusDays(1).atStartOfDay(), to.getValue());
    }

    @Test
    void balanceSheetUnbalancedNegativeIncludedZeroSkipped() {
        ChartOfAccount asset = coa("1001", AccountType.ASSET, NormalBalance.DEBIT, null);
        ChartOfAccount zeroLiability = coa("2001", AccountType.LIABILITY, NormalBalance.CREDIT, null);
        when(port.findAllActiveChartOfAccounts()).thenReturn(List.of(asset, zeroLiability));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("1001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.DEBIT, "100.00"), entry(EntryType.CREDIT, "150.00")));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("2001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.CREDIT, "300.00"), entry(EntryType.DEBIT, "300.00")));

        BalanceSheetResponse r = service.getBalanceSheet(AS_OF);

        assertEquals(1, r.getAssets().size());
        assertEquals(0, new BigDecimal("-50.00").compareTo(r.getAssets().get(0).getBalance()));
        assertTrue(r.getLiabilities().isEmpty());
        assertFalse(r.isBalanced());
    }

    @Test
    void balanceSheetNullTypeEntryExcludedFromSums() {
        ChartOfAccount asset = coa("1001", AccountType.ASSET, NormalBalance.DEBIT, null);
        when(port.findAllActiveChartOfAccounts()).thenReturn(List.of(asset));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("1001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.DEBIT, "100.00"),
                        entry(null, "999.00"), entry(EntryType.CREDIT, "20.00")));

        BalanceSheetResponse r = service.getBalanceSheet(AS_OF);

        assertEquals(0, new BigDecimal("80.00").compareTo(r.getTotalAssets()));
    }

    @Test
    void balanceSheetEmptyCoaListBalancedZeroTotals() {
        when(port.findAllActiveChartOfAccounts()).thenReturn(List.of());
        LocalDateTime before = LocalDateTime.now();

        BalanceSheetResponse r = service.getBalanceSheet(AS_OF);

        assertTrue(r.getAssets().isEmpty() && r.getLiabilities().isEmpty() && r.getEquity().isEmpty());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getTotalAssets()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getTotalLiabilities()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getTotalEquity()));
        assertTrue(r.isBalanced());
        assertGeneratedInWindow(r.getGeneratedAt(), before, LocalDateTime.now());
        verify(port, never()).findLedgerEntriesByCoaCodeAndDateRange(any(), any(), any());
    }

    // ---------- income statement ----------

    @Test
    void incomeStatementBucketsNetIncomeCategoryFallbackAndRange() {
        ChartOfAccount revenue = coa("4001", AccountType.REVENUE, NormalBalance.CREDIT, AccountCategory.USER_WALLET);
        ChartOfAccount expense = coa("5001", AccountType.EXPENSE, NormalBalance.DEBIT, null);
        ChartOfAccount asset = coa("1001", AccountType.ASSET, NormalBalance.DEBIT, null);
        when(port.findAllActiveChartOfAccounts()).thenReturn(List.of(revenue, expense, asset));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("4001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.CREDIT, "1000.00"), entry(EntryType.DEBIT, "200.00")));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("5001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.DEBIT, "300.00"), entry(EntryType.CREDIT, "50.00")));
        LocalDate from = LocalDate.of(2026, 3, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);

        LocalDateTime before = LocalDateTime.now();
        IncomeStatementResponse r = service.getIncomeStatement(from, to);
        LocalDateTime after = LocalDateTime.now();

        assertEquals(from, r.getPeriodFrom());
        assertEquals(to, r.getPeriodTo());
        assertEquals(1, r.getRevenues().size());
        assertEquals("4001", r.getRevenues().get(0).getCoaCode());
        assertEquals("Name-4001", r.getRevenues().get(0).getAccountName());
        assertEquals("USER_WALLET", r.getRevenues().get(0).getCategory());
        assertEquals(0, new BigDecimal("800.00").compareTo(r.getRevenues().get(0).getAmount()));
        assertEquals("5001", r.getExpenses().get(0).getCoaCode());
        assertEquals("Name-5001", r.getExpenses().get(0).getAccountName());
        assertEquals("EXPENSE", r.getExpenses().get(0).getCategory());
        assertEquals(0, new BigDecimal("250.00").compareTo(r.getExpenses().get(0).getAmount()));
        assertEquals(0, new BigDecimal("800.00").compareTo(r.getTotalRevenue()));
        assertEquals(0, new BigDecimal("250.00").compareTo(r.getTotalExpenses()));
        assertEquals(0, new BigDecimal("550.00").compareTo(r.getNetIncome()));
        assertGeneratedInWindow(r.getGeneratedAt(), before, after);
        verify(port, never()).findLedgerEntriesByCoaCodeAndDateRange(eq("1001"), any(), any());

        ArgumentCaptor<LocalDateTime> fromCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> toCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(port).findLedgerEntriesByCoaCodeAndDateRange(eq("4001"), fromCaptor.capture(), toCaptor.capture());
        assertEquals(from.atStartOfDay(), fromCaptor.getValue());
        assertEquals(to.plusDays(1).atStartOfDay(), toCaptor.getValue());
    }

    @Test
    void incomeStatementNegativeNetAndZeroExpenseSkipped() {
        ChartOfAccount revenue = coa("4001", AccountType.REVENUE, NormalBalance.CREDIT, null);
        ChartOfAccount expense = coa("5001", AccountType.EXPENSE, NormalBalance.DEBIT, null);
        ChartOfAccount zeroExpense = coa("5002", AccountType.EXPENSE, NormalBalance.DEBIT, null);
        when(port.findAllActiveChartOfAccounts()).thenReturn(List.of(revenue, expense, zeroExpense));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("4001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.CREDIT, "100.00")));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("5001"), any(), any()))
                .thenReturn(List.of(entry(EntryType.DEBIT, "300.00")));
        when(port.findLedgerEntriesByCoaCodeAndDateRange(eq("5002"), any(), any()))
                .thenReturn(List.of(entry(EntryType.DEBIT, "50.00"), entry(EntryType.CREDIT, "50.00")));

        IncomeStatementResponse r = service.getIncomeStatement(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));

        assertEquals(1, r.getExpenses().size());
        assertEquals(0, new BigDecimal("-200.00").compareTo(r.getNetIncome()));
    }

    @Test
    void incomeStatementEmptyCoaListAllZero() {
        when(port.findAllActiveChartOfAccounts()).thenReturn(List.of());

        IncomeStatementResponse r = service.getIncomeStatement(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));

        assertTrue(r.getRevenues().isEmpty() && r.getExpenses().isEmpty());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getNetIncome()));
    }

    // ---------- daily settlement ----------

    private JournalEntry journal(String number, List<LedgerEntry> entries) {
        JournalEntry journal = new JournalEntry();
        journal.setJournalNumber(number);
        journal.setReferenceType("TRANSFER");
        journal.setReferenceId("ref-" + number);
        journal.setEntries(entries);
        journal.setPostedAt(LocalDateTime.of(2026, 3, 15, 10, 30));
        return journal;
    }

    @Test
    void dailyFirstDebitCreditWinsSumsAndTotals() {
        JournalEntry j1 = journal("JRN-1", List.of(
                entry(EntryType.DEBIT, "70000.00", "1111", "acc-d1"),
                entry(EntryType.DEBIT, "30000.00", "2222", "acc-d2"),
                entry(EntryType.CREDIT, "40000.00", null, "acc-c1"),
                entry(EntryType.CREDIT, "60000.00", "9999", "acc-c2")));
        JournalEntry j2 = journal("JRN-2", List.of(
                entry(EntryType.CREDIT, "25000.00", "3333", "acc-c3")));
        when(port.findJournalsByPostedAtBetween(any(), any())).thenReturn(List.of(j1, j2));

        LocalDate date = LocalDate.of(2026, 3, 15);
        LocalDateTime before = LocalDateTime.now();
        DailySettlementResponse r = service.getDailySettlementReport(date);
        LocalDateTime after = LocalDateTime.now();

        assertEquals(date, r.getSettlementDate());
        assertEquals(2, r.getTotalTransactions());
        assertEquals(0, new BigDecimal("100000.00").compareTo(r.getTotalDebits()));
        assertEquals(0, new BigDecimal("125000.00").compareTo(r.getTotalCredits()));
        assertEquals(0, new BigDecimal("-25000.00").compareTo(r.getNetSettlement()));
        assertGeneratedInWindow(r.getGeneratedAt(), before, after);

        DailySettlementResponse.SettlementEntry e1 = r.getEntries().get(0);
        assertEquals("JRN-1", e1.getJournalNumber());
        assertEquals("TRANSFER", e1.getReferenceType());
        assertEquals("ref-JRN-1", e1.getReferenceId());
        assertEquals("1111", e1.getDebitAccount());
        assertEquals("acc-c1", e1.getCreditAccount());
        assertEquals(0, new BigDecimal("100000.00").compareTo(e1.getAmount()));
        assertEquals(j1.getPostedAt(), e1.getPostedAt());
        assertEquals("N/A", r.getEntries().get(1).getDebitAccount());
        assertEquals("3333", r.getEntries().get(1).getCreditAccount());
        // amount is the summary-side DEBIT total: JRN-2 has no debits -> ZERO (a credit swap would read 25000)
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getEntries().get(1).getAmount()));

        ArgumentCaptor<LocalDateTime> from = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> to = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(port).findJournalsByPostedAtBetween(from.capture(), to.capture());
        assertEquals(date.atStartOfDay(), from.getValue());
        assertEquals(date.plusDays(1).atStartOfDay(), to.getValue());
    }

    @Test
    void dailyEmptyEntriesJournalBothNA() {
        JournalEntry journal = new JournalEntry();
        journal.setJournalNumber("JRN-EMPTY");
        journal.setEntries(List.of());
        journal.setPostedAt(LocalDateTime.of(2026, 3, 15, 11, 0));
        when(port.findJournalsByPostedAtBetween(any(), any())).thenReturn(List.of(journal));

        DailySettlementResponse r = service.getDailySettlementReport(LocalDate.of(2026, 3, 15));

        assertEquals(1, r.getTotalTransactions());
        assertEquals("N/A", r.getEntries().get(0).getDebitAccount());
        assertEquals("N/A", r.getEntries().get(0).getCreditAccount());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getEntries().get(0).getAmount()));
    }

    @Test
    void dailyEmptyJournalListAllZero() {
        when(port.findJournalsByPostedAtBetween(any(), any())).thenReturn(List.of());

        DailySettlementResponse r = service.getDailySettlementReport(LocalDate.of(2026, 3, 15));

        assertEquals(0, r.getTotalTransactions());
        assertTrue(r.getEntries().isEmpty());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getTotalDebits()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getNetSettlement()));
    }
}
