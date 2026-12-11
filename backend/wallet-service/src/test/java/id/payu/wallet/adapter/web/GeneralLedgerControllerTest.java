package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.domain.port.in.GeneralLedgerUseCase;
import id.payu.wallet.interfaces.dto.BalanceSheetResponse;
import id.payu.wallet.interfaces.dto.DailySettlementResponse;
import id.payu.wallet.interfaces.dto.IncomeStatementResponse;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of GeneralLedgerController
 * (wallet-service). No prior controller test exists.
 *
 * <p>The two null-to-today defaults (balance-sheet, daily-settlement) are
 * separate copies and pinned separately with a before/after window assert
 * (midnight-boundary safe). Income-statement from/to are distinct sentinels
 * to kill argument-swap mutants; null passthrough is NOT pinned (required
 * @RequestParam makes it HTTP-unreachable). BYPASSED: @PreAuthorize,
 * @RequestParam/@DateTimeFormat binding.
 */
class GeneralLedgerControllerTest {

    private GeneralLedgerController controller;
    private GeneralLedgerUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(GeneralLedgerUseCase.class);
        controller = new GeneralLedgerController(useCase);
    }

    @Test
    void balanceSheetExplicitDateCaptor() {
        BalanceSheetResponse sentinel = new BalanceSheetResponse();
        LocalDate asOf = LocalDate.of(2026, 2, 28);
        when(useCase.getBalanceSheet(asOf)).thenReturn(sentinel);

        ResponseEntity<ApiResponse<BalanceSheetResponse>> r = controller.getBalanceSheet(asOf);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(sentinel, r.getBody().getData());
        verify(useCase).getBalanceSheet(asOf);
    }

    @Test
    void balanceSheetNullDefaultsTodayWindow() {
        BalanceSheetResponse sentinel = new BalanceSheetResponse();
        ArgumentCaptor<LocalDate> captor = ArgumentCaptor.forClass(LocalDate.class);
        when(useCase.getBalanceSheet(captor.capture())).thenReturn(sentinel);

        LocalDate before = LocalDate.now();
        controller.getBalanceSheet(null);
        LocalDate after = LocalDate.now();

        LocalDate effective = captor.getValue();
        assertTrue(!effective.isBefore(before) && !effective.isAfter(after));
    }

    @Test
    void incomeStatementDistinctFromToSwapKiller() {
        IncomeStatementResponse sentinel = new IncomeStatementResponse();
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);
        when(useCase.getIncomeStatement(from, to)).thenReturn(sentinel);

        ResponseEntity<ApiResponse<IncomeStatementResponse>> r = controller.getIncomeStatement(from, to);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(sentinel, r.getBody().getData());
        verify(useCase).getIncomeStatement(eq(from), eq(to));
    }

    @Test
    void dailySettlementExplicitDateCaptor() {
        DailySettlementResponse sentinel = new DailySettlementResponse();
        LocalDate date = LocalDate.of(2026, 3, 5);
        when(useCase.getDailySettlementReport(date)).thenReturn(sentinel);

        ResponseEntity<ApiResponse<DailySettlementResponse>> r = controller.getDailySettlement(date);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(sentinel, r.getBody().getData());
        verify(useCase).getDailySettlementReport(date);
    }

    @Test
    void dailySettlementNullDefaultsTodayWindow() {
        DailySettlementResponse sentinel = new DailySettlementResponse();
        ArgumentCaptor<LocalDate> captor = ArgumentCaptor.forClass(LocalDate.class);
        when(useCase.getDailySettlementReport(captor.capture())).thenReturn(sentinel);

        LocalDate before = LocalDate.now();
        controller.getDailySettlement(null);
        LocalDate after = LocalDate.now();

        LocalDate effective = captor.getValue();
        assertTrue(!effective.isBefore(before) && !effective.isAfter(after));
    }
}
