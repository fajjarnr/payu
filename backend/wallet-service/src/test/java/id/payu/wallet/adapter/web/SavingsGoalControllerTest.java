package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.domain.model.SavingsGoal;
import id.payu.wallet.domain.model.SavingsGoalStatus;
import id.payu.wallet.domain.port.in.SavingsGoalUseCase;
import id.payu.wallet.interfaces.dto.SavingsGoalRequest;
import id.payu.wallet.interfaces.dto.SavingsGoalResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Characterization of SavingsGoalController (wallet-service).
 *
 * <p>Plain instantiation with a mocked SavingsGoalUseCase; identity is the
 * Jwt PARAMETER's subject (real Jwt fixtures via builder — no mock final
 * class, no SecurityContext). Not a BaseController: bodies are
 * ApiResponse.success(...) with manual statuses (201 create has NO Location
 * header). Bypassed: @PreAuthorize, @Idempotent, @Valid, binding.
 *
 * <p>Pinned quirks: toResponse(null domain) returns null (list elements pass
 * through as null too); progressPercentage is BigDecimal.ZERO (scale 0)
 * unless target &gt; 0, then current*100/target at scale 2 HALF_EVEN —
 * unclamped above 100, and a null currentAmount NPEs at multiply. Fixtures
 * use no-arg + setters because the all-args ctor/builder coerce null
 * currentAmount to ZERO and null status to ACTIVE, which would hide those
 * branches. A null Jwt parameter NPEs at getSubject() before the use case
 * (representative pin on create; per-endpoint subject captors pin the rest).
 */
class SavingsGoalControllerTest {

    private SavingsGoalController controller;
    private SavingsGoalUseCase useCase;

    private static final UUID WALLET_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID GOAL_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final String SUBJECT = "user-42";

    @BeforeEach
    void setUp() {
        useCase = mock(SavingsGoalUseCase.class);
        controller = new SavingsGoalController(useCase);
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

    private SavingsGoal goalFixture(BigDecimal current, BigDecimal target) {
        SavingsGoal goal = new SavingsGoal();
        goal.setId(GOAL_ID);
        goal.setPocketId(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"));
        goal.setName("Emergency fund");
        goal.setDescription("rainy day");
        goal.setTargetAmount(target);
        goal.setCurrentAmount(current);
        goal.setCurrency("IDR");
        goal.setDeadline(LocalDate.of(2026, 12, 31));
        goal.setStatus(SavingsGoalStatus.ACTIVE);
        goal.setIcon("piggy");
        goal.setColor("#054d28");
        goal.setCreatedAt(LocalDateTime.of(2026, 1, 10, 8, 0));
        goal.setCompletedAt(LocalDateTime.of(2026, 6, 10, 8, 0));
        return goal;
    }

    private SavingsGoalRequest requestFixture() {
        SavingsGoalRequest request = new SavingsGoalRequest();
        request.setName("Emergency fund");
        request.setDescription("rainy day");
        request.setTargetAmount(new BigDecimal("10000000.00"));
        request.setDeadline(LocalDate.of(2026, 12, 31));
        request.setIcon("piggy");
        request.setColor("#054d28");
        return request;
    }

    // ---------- progress + mapping (via create) ----------

    @Test
    void createProgressHalfEvenDiscriminatorAndFullMapping() {
        when(useCase.createSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(goalFixture(new BigDecimal("1"), new BigDecimal("800")));

        ResponseEntity<ApiResponse<SavingsGoalResponse>> r =
                controller.createSavingsGoal(WALLET_ID, requestFixture(), jwt(SUBJECT));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        SavingsGoalResponse body = r.getBody().getData();
        // 1*100/800 = 0.125 -> HALF_EVEN scale 2 = 0.12 (HALF_UP would give 0.13)
        assertEquals(new BigDecimal("0.12"), body.getProgressPercentage());
        assertEquals(GOAL_ID, body.getId());
        assertEquals(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"), body.getPocketId());
        assertEquals("Emergency fund", body.getName());
        assertEquals("rainy day", body.getDescription());
        assertEquals(new BigDecimal("800"), body.getTargetAmount());
        assertEquals(new BigDecimal("1"), body.getCurrentAmount());
        assertEquals("IDR", body.getCurrency());
        assertEquals(LocalDate.of(2026, 12, 31), body.getDeadline());
        assertEquals("ACTIVE", body.getStatus());
        assertEquals("piggy", body.getIcon());
        assertEquals("#054d28", body.getColor());
        assertEquals(LocalDateTime.of(2026, 1, 10, 8, 0), body.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 6, 10, 8, 0), body.getCompletedAt());
    }

    private BigDecimal progressOf(BigDecimal current, BigDecimal target) {
        when(useCase.createSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(goalFixture(current, target));
        return controller.createSavingsGoal(WALLET_ID, requestFixture(), jwt(SUBJECT))
                .getBody().getData().getProgressPercentage();
    }

    @Test
    void progressThirdAndUnclampedOver100() {
        assertEquals(new BigDecimal("33.33"), progressOf(new BigDecimal("1"), new BigDecimal("3")));
        assertEquals(new BigDecimal("150.00"), progressOf(new BigDecimal("3"), new BigDecimal("2")));
    }

    @Test
    void progressZeroNegativeNullTargetAllScaleZero() {
        assertEquals(BigDecimal.ZERO, progressOf(new BigDecimal("5"), BigDecimal.ZERO));
        assertEquals(BigDecimal.ZERO, progressOf(new BigDecimal("5"), new BigDecimal("-100")));
        assertEquals(BigDecimal.ZERO, progressOf(new BigDecimal("5"), null));
    }

    @Test
    void progressNullCurrentWithPositiveTargetNpes() {
        SavingsGoal goal = goalFixture(null, new BigDecimal("100"));
        goal.setCurrentAmount(null);
        when(useCase.createSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(goal);

        assertThrows(NullPointerException.class,
                () -> controller.createSavingsGoal(WALLET_ID, requestFixture(), jwt(SUBJECT)));
    }

    @Test
    void nullStatusMapsToNullStringGuarded() {
        SavingsGoal goal = goalFixture(new BigDecimal("1"), new BigDecimal("2"));
        goal.setStatus(null);
        when(useCase.createSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(goal);

        assertNull(controller.createSavingsGoal(WALLET_ID, requestFixture(), jwt(SUBJECT))
                .getBody().getData().getStatus());
    }

    @Test
    void createReturnsNullDataWhenUseCaseReturnsNullGoal() {
        when(useCase.createSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(null);

        ResponseEntity<ApiResponse<SavingsGoalResponse>> r =
                controller.createSavingsGoal(WALLET_ID, requestFixture(), jwt(SUBJECT));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertNull(r.getBody().getData());
    }

    // ---------- captors per endpoint ----------

    @Test
    void createCaptorEightArgsSubjectFromJwt() {
        when(useCase.createSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(goalFixture(new BigDecimal("0"), new BigDecimal("100")));

        controller.createSavingsGoal(WALLET_ID, requestFixture(), jwt(SUBJECT));

        verify(useCase).createSavingsGoal(eq(WALLET_ID), eq(SUBJECT), eq("Emergency fund"),
                eq("rainy day"), eq(new BigDecimal("10000000.00")), eq(LocalDate.of(2026, 12, 31)),
                eq("piggy"), eq("#054d28"));
    }

    @Test
    void createJwtWithoutSubjectPassesNullSubjectToUseCase() {
        when(useCase.createSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(goalFixture(new BigDecimal("0"), new BigDecimal("100")));

        controller.createSavingsGoal(WALLET_ID, requestFixture(), jwt(null));

        verify(useCase).createSavingsGoal(eq(WALLET_ID), eq(null), any(), any(), any(), any(), any(), any());
    }

    @Test
    void createNullJwtNpesBeforeUseCase() {
        assertThrows(NullPointerException.class,
                () -> controller.createSavingsGoal(WALLET_ID, requestFixture(), null));
        verifyNoInteractions(useCase);
    }

    @Test
    void getListCaptorAndNullElementPassthrough() {
        SavingsGoal goal = goalFixture(new BigDecimal("50"), new BigDecimal("100"));
        when(useCase.getSavingsGoals(WALLET_ID, SUBJECT)).thenReturn(Arrays.asList(goal, null));

        ResponseEntity<ApiResponse<List<SavingsGoalResponse>>> r =
                controller.getSavingsGoals(WALLET_ID, jwt(SUBJECT));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().getData().size());
        assertEquals(new BigDecimal("50.00"), r.getBody().getData().get(0).getProgressPercentage());
        assertNull(r.getBody().getData().get(1));
        verify(useCase).getSavingsGoals(WALLET_ID, SUBJECT);
    }

    @Test
    void updateCaptorNineArgsSubjectThird() {
        when(useCase.updateSavingsGoal(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(goalFixture(new BigDecimal("10"), new BigDecimal("100")));

        ResponseEntity<ApiResponse<SavingsGoalResponse>> r =
                controller.updateSavingsGoal(WALLET_ID, GOAL_ID, requestFixture(), jwt(SUBJECT));
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());

        verify(useCase).updateSavingsGoal(eq(WALLET_ID), eq(GOAL_ID), eq(SUBJECT), eq("Emergency fund"),
                eq("rainy day"), eq(new BigDecimal("10000000.00")), eq(LocalDate.of(2026, 12, 31)),
                eq("piggy"), eq("#054d28"));
    }

    @Test
    void deleteHappySuccessNullDataCaptor() {
        ResponseEntity<ApiResponse<Void>> r = controller.deleteSavingsGoal(WALLET_ID, GOAL_ID, jwt(SUBJECT));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertNull(r.getBody().getData());
        verify(useCase).deleteSavingsGoal(WALLET_ID, GOAL_ID, SUBJECT);
    }

    @Test
    void pauseCaptorAndMapping() {
        when(useCase.pauseSavingsGoal(WALLET_ID, GOAL_ID, SUBJECT))
                .thenReturn(goalFixture(new BigDecimal("10"), new BigDecimal("100")));

        ResponseEntity<ApiResponse<SavingsGoalResponse>> r =
                controller.pauseSavingsGoal(WALLET_ID, GOAL_ID, jwt(SUBJECT));
        assertEquals(HttpStatus.OK, r.getStatusCode());
        SavingsGoalResponse body = r.getBody().getData();

        assertEquals(new BigDecimal("10.00"), body.getProgressPercentage());
        verify(useCase).pauseSavingsGoal(WALLET_ID, GOAL_ID, SUBJECT);
    }

    @Test
    void resumeCaptor() {
        when(useCase.resumeSavingsGoal(WALLET_ID, GOAL_ID, SUBJECT))
                .thenReturn(goalFixture(new BigDecimal("10"), new BigDecimal("100")));

        ResponseEntity<ApiResponse<SavingsGoalResponse>> r =
                controller.resumeSavingsGoal(WALLET_ID, GOAL_ID, jwt(SUBJECT));
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());

        verify(useCase).resumeSavingsGoal(WALLET_ID, GOAL_ID, SUBJECT);
    }
}
