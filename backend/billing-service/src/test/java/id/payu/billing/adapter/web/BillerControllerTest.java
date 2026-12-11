package id.payu.billing.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import id.payu.api.common.response.ApiResponse;
import id.payu.billing.exception.BillerNotFoundException;
import id.payu.billing.interfaces.dto.BillerDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Plain-instantiation characterization of BillerController (billing-service).
 *
 * <p>Delta over BillerResourceTest (MockMvc: PLN fields, INDOVISION fee 2500,
 * FIFASTRA fee 5000, category filtering via hasItems, unordered categories,
 * 404 status only): exact ordered 23-code list, equalsIgnoreCase cells,
 * unknown/blank empties, remaining fee-table cells (mobile ZERO, ewallet
 * 1000, water 2000), denominations mobile-vs-null, exact ordered categories,
 * and the exception pin below. Happy paths already covered over HTTP are not
 * re-pinned beyond the delta cells.
 *
 * <p>KNOWN DEFECT pinned as-is (ticket BILLER-NOTFOUND-MSG-001): the 1-arg
 * BillerNotFoundException ctor binds to ResourceNotFoundException(String,
 * String), so the "message" argument becomes a resourceId and getMessage()
 * is the MANGLED "BILLER_NOT_FOUND with id 'Biller not found: &lt;code&gt;' not
 * found" with code NOT_FOUND. Fixing the ctor semantics is a separate
 * production ticket; this characterization must not be loosened to contains().
 */
class BillerControllerTest {

    private final BillerController controller = new BillerController();

    private List<String> codes(ApiResponse<List<BillerDto>> r) {
        assertTrue(r.isSuccess());
        assertNull(r.getError());
        return r.getData().stream().map(BillerDto::code).toList();
    }

    @Test
    void listNullCategoryAll23OrderedLiteralCodes() {
        ApiResponse<List<BillerDto>> r = controller.listBillers(null);

        assertEquals(List.of("PLN", "PDAM", "TELKOMSEL", "XL", "INDOSAT", "TRI", "SMARTFREN", "TELKOM",
                "BPJS", "PGAS", "GOPAY", "OVO", "DANA", "LINKAJA", "INDOVISION", "TRANSTV", "KVISION",
                "MNC_VISION", "FIFASTRA", "BFI", "ADIRA", "WOM", "MEGA_FINANCE"), codes(r));
    }

    @Test
    void listElectricityLowercasePlnFee2500DenomsNull() {
        ApiResponse<List<BillerDto>> r = controller.listBillers("electricity");

        assertEquals(List.of("PLN"), codes(r));
        BillerDto pln = r.getData().get(0);
        assertEquals("Listrik PLN", pln.displayName());
        assertEquals("electricity", pln.category());
        assertEquals(new BigDecimal("2500"), pln.adminFee());
        assertNull(pln.denominations());
    }

    @Test
    void listElectricityUppercaseEqualsIgnoreCase() {
        assertEquals(List.of("PLN"), codes(controller.listBillers("ELECTRICITY")));
    }

    @Test
    void listEwalletOrderFourFee1000() {
        ApiResponse<List<BillerDto>> r = controller.listBillers("ewallet");

        assertEquals(List.of("GOPAY", "OVO", "DANA", "LINKAJA"), codes(r));
        assertEquals(new BigDecimal("1000"), r.getData().get(0).adminFee());
        assertNull(r.getData().get(0).denominations());
    }

    @Test
    void listMobileFeeZeroDenominationsExact() {
        ApiResponse<List<BillerDto>> r = controller.listBillers("mobile");

        assertEquals(List.of("TELKOMSEL", "XL", "INDOSAT", "TRI", "SMARTFREN"), codes(r));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getData().get(0).adminFee()));
        assertEquals(List.of("5000", "10000", "20000", "25000", "50000", "100000"),
                r.getData().get(0).denominations());
    }

    @Test
    void listWaterFee2000() {
        ApiResponse<List<BillerDto>> r = controller.listBillers("water");

        assertEquals(List.of("PDAM"), codes(r));
        assertEquals(new BigDecimal("2000"), r.getData().get(0).adminFee());
    }

    @Test
    void listUnknownCategoryEmptySuccess() {
        ApiResponse<List<BillerDto>> r = controller.listBillers("bogus");

        assertTrue(r.isSuccess());
        assertEquals(0, r.getData().size());
    }

    @Test
    void listBlankCategoryEmptyNonNullFilterApplies() {
        ApiResponse<List<BillerDto>> r = controller.listBillers("");

        assertTrue(r.isSuccess());
        assertEquals(0, r.getData().size());
    }

    @Test
    void getBillerLowercaseCodeProceeds() {
        ApiResponse<BillerDto> r = controller.getBiller("pln");

        assertTrue(r.isSuccess());
        assertEquals("PLN", r.getData().code());
        assertEquals(new BigDecimal("2500"), r.getData().adminFee());
        assertNull(r.getData().denominations());
    }

    @Test
    void getBillerAbsentPinsMangledExceptionMessage() {
        BillerNotFoundException ex = assertThrows(BillerNotFoundException.class,
                () -> controller.getBiller("NoPe"));

        assertEquals("BILLER_NOT_FOUND with id 'Biller not found: NoPe' not found", ex.getMessage());
        assertEquals("NOT_FOUND", ex.getCode());
        assertEquals("BILLER_NOT_FOUND", ex.getResourceType());
        assertEquals("Biller not found: NoPe", ex.getResourceId());
    }

    @Test
    void getBillerBlankCodeMangledExceptionMessage() {
        BillerNotFoundException ex = assertThrows(BillerNotFoundException.class,
                () -> controller.getBiller(""));

        assertEquals("BILLER_NOT_FOUND with id 'Biller not found: ' not found", ex.getMessage());
        assertEquals("Biller not found: ", ex.getResourceId());
    }

    @Test
    void listCategoriesExactOrderedNine() {
        ApiResponse<List<String>> r = controller.listCategories();

        assertTrue(r.isSuccess());
        assertEquals(List.of("electricity", "water", "mobile", "internet", "insurance", "utility",
                "ewallet", "tv_cable", "multifinance"), r.getData());
    }
}
