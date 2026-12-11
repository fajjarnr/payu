package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.domain.model.AccountType;
import id.payu.wallet.domain.model.ChartOfAccount;
import id.payu.wallet.domain.port.in.ChartOfAccountUseCase;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of ChartOfAccountController
 * (wallet-service). No prior controller test exists.
 *
 * <p>getByType parses via AccountType.valueOf(type.toUpperCase()) BEFORE the
 * useCase: invalid/blank -> IAE, null -> NPE, all with no service interaction.
 * toUpperCase() uses the JVM default locale (no Locale.ROOT in production);
 * the lowercase fixture "asset" contains no "i" so it is locale-safe, while
 * "liability"/"equity" would flake under a Turkish default locale — limitation
 * stated, not claimed away. BYPASSED: @PreAuthorize, path binding.
 */
class ChartOfAccountControllerTest {

    private ChartOfAccountController controller;
    private ChartOfAccountUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(ChartOfAccountUseCase.class);
        controller = new ChartOfAccountController(useCase);
    }

    @Test
    void getAllAccountsAssertSameList() {
        List<ChartOfAccount> accounts = List.of(new ChartOfAccount(), new ChartOfAccount());
        when(useCase.getAllActiveAccounts()).thenReturn(accounts);

        ResponseEntity<ApiResponse<List<ChartOfAccount>>> r = controller.getAllAccounts();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(accounts, r.getBody().getData());
        verify(useCase).getAllActiveAccounts();
    }

    @Test
    void getByCodePresentAssertSame() {
        ChartOfAccount account = new ChartOfAccount();
        when(useCase.getByCode("1100")).thenReturn(Optional.of(account));

        ResponseEntity<ApiResponse<ChartOfAccount>> r = controller.getByCode("1100");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(account, r.getBody().getData());
        verify(useCase).getByCode("1100");
    }

    @Test
    void getByCodeAbsentIAEExactMessageVerbatimCode() {
        when(useCase.getByCode("404-XYZ")).thenReturn(Optional.empty());

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.getByCode("404-XYZ"));
        assertEquals("Account not found: 404-XYZ", thrown.getMessage());
    }

    @Test
    void getByTypeLowercaseAssetProceedsEnum() {
        List<ChartOfAccount> accounts = List.of(new ChartOfAccount());
        when(useCase.getByType(AccountType.ASSET)).thenReturn(accounts);

        ResponseEntity<ApiResponse<List<ChartOfAccount>>> r = controller.getByType("asset");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(accounts, r.getBody().getData());
        verify(useCase).getByType(eq(AccountType.ASSET));
    }

    @Test
    void getByTypeInvalidIAEBeforeUseCase() {
        assertThrows(IllegalArgumentException.class, () -> controller.getByType("bogus"));
        verifyNoInteractions(useCase);
    }

    @Test
    void getByTypeBlankIAEBeforeUseCase() {
        assertThrows(IllegalArgumentException.class, () -> controller.getByType(" "));
        verifyNoInteractions(useCase);
    }

    @Test
    void getByTypeNullNPEBeforeUseCase() {
        assertThrows(NullPointerException.class, () -> controller.getByType(null));
        verifyNoInteractions(useCase);
    }

    @Test
    void getChildrenCaptor() {
        UUID parentId = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
        List<ChartOfAccount> children = List.of(new ChartOfAccount());
        when(useCase.getChildren(parentId)).thenReturn(children);

        ResponseEntity<ApiResponse<List<ChartOfAccount>>> r = controller.getChildren(parentId);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(children, r.getBody().getData());
        verify(useCase).getChildren(parentId);
    }
}
