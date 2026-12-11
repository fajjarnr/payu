package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import id.payu.partner.application.service.SandboxDataSeederService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of SandboxController (/admin/sandbox).
 *
 * <p>Plain instantiation bypasses @PreAuthorize (seed: ADMIN; accounts/VA/
 * scenarios: ADMIN or PARTNER_ADMIN; status: none at all) — no authorization
 * coverage is claimed. Scenario/status maps pin the seeder CONSTANTS by
 * reference (wiring) plus one literal-value test per constant (seeder truth);
 * controller literals (environment/domain/testApiKey/features) pin literally.
 * seedAllTestData declares no checked exceptions, so failure breadth is
 * pinned with RuntimeException + IllegalStateException subtype.
 */
class SandboxControllerTest {

    private SandboxController controller;
    private SandboxDataSeederService seeder;

    @BeforeEach
    void setUp() {
        seeder = mock(SandboxDataSeederService.class);
        controller = new SandboxController(seeder);
    }

    @Test
    void seedSuccess200SameResultInstance() {
 SandboxDataSeederService.SandboxSeedResult result =
 new SandboxDataSeederService.SandboxSeedResult(List.of("merchant-1"), List.of());
        when(seeder.seedAllTestData()).thenReturn(result);

 ResponseEntity<ApiResponse<SandboxDataSeederService.SandboxSeedResult>> r = controller.seedTestData();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(result, r.getBody().getData());
    }

    @Test
    void seedRuntimeFailure500SeedFailedExactMessage() {
        when(seeder.seedAllTestData()).thenThrow(new RuntimeException("db down"));

 ResponseEntity<ApiResponse<SandboxDataSeederService.SandboxSeedResult>> r = controller.seedTestData();

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, r.getStatusCode());
        assertEquals("SEED_FAILED", r.getBody().getError().getCode());
        assertEquals("Failed to seed test data: db down", r.getBody().getError().getMessage());
        assertNull(r.getBody().getData());
    }

    @Test
    void seedIllegalStateSubtypeAlso500SameBranch() {
        when(seeder.seedAllTestData()).thenThrow(new IllegalStateException("bad state"));

 ResponseEntity<ApiResponse<SandboxDataSeederService.SandboxSeedResult>> r = controller.seedTestData();

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, r.getStatusCode());
        assertEquals("SEED_FAILED", r.getBody().getError().getCode());
        assertEquals("Failed to seed test data: bad state", r.getBody().getError().getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void accountsAndVaDelegateSameLists() {
        List<Object> accounts = (List<Object>) (List<?>) mock(List.class);
        when(seeder.getTestBankAccounts()).thenReturn((List) accounts);
        ResponseEntity<ApiResponse<List<SandboxDataSeederService.TestBankAccount>>> r1 =
                controller.getTestBankAccounts();
        assertEquals(HttpStatus.OK, r1.getStatusCode());
        assertSame(accounts, r1.getBody().getData());

        List<Object> vas = (List<Object>) (List<?>) mock(List.class);
        when(seeder.getTestVaNumbers()).thenReturn((List) vas);
        ResponseEntity<ApiResponse<List<SandboxDataSeederService.TestVaNumber>>> r2 =
                controller.getTestVaNumbers();
        assertEquals(HttpStatus.OK, r2.getStatusCode());
        assertSame(vas, r2.getBody().getData());
    }

    @Test
    void scenariosMapExactWithConstantReferences() {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getTestScenarios();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        Map<String, Object> expected = Map.of(
                "success_transfer", Map.of(
                        "description", "Successful transfer to test account",
                        "testAccount", SandboxDataSeederService.TEST_BCA_ACCOUNT,
                        "testBank", "BCA",
                        "expectedResult", "SUCCESS"),
                "success_qr_payment", Map.of(
                        "description", "Successful QRIS payment",
                        "testMerchant", SandboxDataSeederService.TEST_MERCHANT_001,
                        "expectedResult", "SUCCESS"),
                "insufficient_funds", Map.of(
                        "description", "Transfer with insufficient funds",
                        "testAccount", SandboxDataSeederService.TEST_BNI_ACCOUNT,
                        "testBank", "BNI",
                        "amount", "999999999999",
                        "expectedResult", "FAILED - Insufficient funds"),
                "invalid_account", Map.of(
                        "description", "Transfer to invalid account",
                        "testAccount", "0000000000",
                        "testBank", "BCA",
                        "expectedResult", "FAILED - Invalid account"),
                "pending_transfer", Map.of(
                        "description", "Transfer that remains pending",
                        "testAccount", SandboxDataSeederService.TEST_MANDIRI_ACCOUNT,
                        "testBank", "MANDIRI",
                        "expectedResult", "PENDING"));
        assertEquals(expected, r.getBody().getData());
    }

    @Test
    void statusMapExactLiteralsAndMerchantConstants() {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getSandboxStatus();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        Map<String, Object> expected = Map.of(
                "environment", "sandbox",
                "domain", "payu.fajjjar.my.id",
                "testMerchants", List.of(
                        SandboxDataSeederService.TEST_MERCHANT_001,
                        SandboxDataSeederService.TEST_MERCHANT_002,
                        SandboxDataSeederService.TEST_MERCHANT_003),
                "testApiKey", "payu_test_sandbox_key_12345",
                "features", List.of(
                        "Deterministic responses",
                        "Test data seeding",
                        "Scenario simulation",
                        "No real money movement"));
        assertEquals(expected, r.getBody().getData());
    }

    @Test
    void seederConstantLiteralValues() {
        assertEquals("TEST-MERCHANT-001", SandboxDataSeederService.TEST_MERCHANT_001);
        assertEquals("TEST-MERCHANT-002", SandboxDataSeederService.TEST_MERCHANT_002);
        assertEquals("TEST-MERCHANT-003", SandboxDataSeederService.TEST_MERCHANT_003);
        assertEquals("1234567890", SandboxDataSeederService.TEST_BCA_ACCOUNT);
        assertEquals("0987654321", SandboxDataSeederService.TEST_BNI_ACCOUNT);
        assertEquals("1122334455", SandboxDataSeederService.TEST_MANDIRI_ACCOUNT);
    }
}
