package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import id.payu.wallet.domain.model.RecipientType;
import id.payu.wallet.domain.model.SplitType;
import id.payu.wallet.domain.model.LegStatus;
import id.payu.wallet.domain.model.SplitExecutionStatus;
import id.payu.wallet.domain.model.SplitPaymentExecution;
import id.payu.wallet.domain.model.SplitPaymentLeg;
import id.payu.wallet.domain.model.SplitPaymentRule;
import id.payu.wallet.domain.model.SplitRecipient;
import id.payu.wallet.domain.port.in.SplitPaymentUseCase;
import id.payu.wallet.interfaces.dto.CreateSplitPaymentRuleRequest;
import id.payu.wallet.interfaces.dto.ExecuteSplitPaymentRequest;
import id.payu.wallet.interfaces.dto.SplitPaymentExecutionResponse;
import id.payu.wallet.interfaces.dto.SplitPaymentRuleResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of SplitPaymentController (wallet-service).
 *
 * <p>Plain instantiation with a mocked SplitPaymentUseCase; no auth
 * extraction exists in this controller (role checks are @PreAuthorize
 * container surface, bypassed). No try/catch anywhere: use-case exceptions
 * propagate (pinned once with assertSame).
 *
 * <p>Pinned quirks: recipient DTOs are rebuilt via SplitRecipient.builder
 * (type string valueOf'd only when non-null — null type passes through);
 * SplitType.valueOf on the rule path is case-sensitive and evaluated after
 * the recipients stream, both before the use case; executeSplit branches on
 * ruleId blankness — the rule path never touches request.recipients (null
 * there is safe), the ad-hoc path defaults currency only on null;
 * SplitPaymentRuleResponse.from NPEs on null splitType (unguarded) while
 * null recipients become an empty list; execution from() likewise NPEs on
 * null execution/leg status but guards null legs to empty.
 */
class SplitPaymentControllerTest {

    private SplitPaymentController controller;
    private SplitPaymentUseCase useCase;

    private static final UUID RULE_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID EXECUTION_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(SplitPaymentUseCase.class);
        controller = new SplitPaymentController(useCase);
    }

    private CreateSplitPaymentRuleRequest.RecipientDto recipientDto(String type) {
        CreateSplitPaymentRuleRequest.RecipientDto dto = new CreateSplitPaymentRuleRequest.RecipientDto();
        dto.setRecipientAccountId("acc-recip");
        dto.setRecipientLabel("Seller");
        dto.setType(type);
        dto.setPercentage(new BigDecimal("60.00"));
        dto.setFixedAmount(new BigDecimal("0.00"));
        dto.setPriority(1);
        return dto;
    }

    private CreateSplitPaymentRuleRequest ruleRequest(String splitType, List<CreateSplitPaymentRuleRequest.RecipientDto> recipients) {
        CreateSplitPaymentRuleRequest request = new CreateSplitPaymentRuleRequest();
        request.setPartnerId("partner-1");
        request.setRuleName("Default split");
        request.setSplitType(splitType);
        request.setCurrency(null);
        request.setRecipients(recipients);
        return request;
    }

    private SplitPaymentRule ruleFixture() {
        SplitPaymentRule rule = new SplitPaymentRule();
        rule.setId(RULE_ID);
        rule.setPartnerId("partner-1");
        rule.setRuleName("Default split");
        rule.setSplitType(SplitType.PERCENTAGE);
        rule.setCurrency("IDR");
        rule.setActive(true);
        rule.setCreatedAt(LocalDateTime.of(2026, 1, 10, 9, 0));
        SplitRecipient r1 = new SplitRecipient();
        r1.setId(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"));
        r1.setRecipientAccountId("acc-r1");
        r1.setRecipientLabel("Seller");
        r1.setType(RecipientType.MERCHANT);
        r1.setPercentage(new BigDecimal("60.00"));
        r1.setFixedAmount(new BigDecimal("0.00"));
        r1.setPriority(1);
        SplitRecipient r2 = new SplitRecipient();
        r2.setId(UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed"));
        r2.setRecipientAccountId("acc-r2");
        r2.setRecipientLabel("Platform");
        r2.setType(null);
        r2.setPercentage(new BigDecimal("40.00"));
        r2.setFixedAmount(new BigDecimal("1000.00"));
        r2.setPriority(2);
        rule.setRecipients(List.of(r1, r2));
        return rule;
    }

    private SplitPaymentExecution executionFixture() {
        SplitPaymentExecution execution = new SplitPaymentExecution();
        execution.setId(EXECUTION_ID);
        execution.setSplitRuleId(RULE_ID);
        execution.setPayerAccountId("payer-1");
        execution.setTotalAmount(new BigDecimal("100000.00"));
        execution.setCurrency("IDR");
        execution.setIdempotencyKey("idem-exec-1");
        execution.setStatus(SplitExecutionStatus.COMPLETED);
        execution.setFailureReason("none-reason");
        execution.setCreatedAt(LocalDateTime.of(2026, 3, 1, 10, 0));
        execution.setCompletedAt(LocalDateTime.of(2026, 3, 1, 10, 1));
        SplitPaymentLeg leg = new SplitPaymentLeg();
        leg.setId(UUID.fromString("2a2a2a2a-2222-4abc-9def-0123456789AB".toLowerCase()));
        leg.setRecipientAccountId("acc-r1");
        leg.setRecipientLabel("Seller");
        leg.setAmount(new BigDecimal("60000.00"));
        leg.setStatus(LegStatus.CREDITED);
        leg.setJournalEntryId(UUID.fromString("4d4d4d4d-4444-4abc-9def-0123456789ab"));
        leg.setSettledAt(LocalDateTime.of(2026, 3, 1, 10, 1));
        execution.setLegs(List.of(leg));
        return execution;
    }

    private void assertExecutionMapping(SplitPaymentExecutionResponse r) {
        assertEquals(EXECUTION_ID, r.getId());
        assertEquals(RULE_ID, r.getSplitRuleId());
        assertEquals("payer-1", r.getPayerAccountId());
        assertEquals(new BigDecimal("100000.00"), r.getTotalAmount());
        assertEquals("IDR", r.getCurrency());
        assertEquals("idem-exec-1", r.getIdempotencyKey());
        assertEquals("COMPLETED", r.getStatus());
        assertEquals("none-reason", r.getFailureReason());
        assertEquals(LocalDateTime.of(2026, 3, 1, 10, 0), r.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 10, 1), r.getCompletedAt());
        assertEquals(1, r.getLegs().size());
        assertEquals(UUID.fromString("2a2a2a2a-2222-4abc-9def-0123456789ab"), r.getLegs().get(0).getId());
        assertEquals("acc-r1", r.getLegs().get(0).getRecipientAccountId());
        assertEquals("Seller", r.getLegs().get(0).getRecipientLabel());
        assertEquals(new BigDecimal("60000.00"), r.getLegs().get(0).getAmount());
        assertEquals("CREDITED", r.getLegs().get(0).getStatus());
        assertEquals(UUID.fromString("4d4d4d4d-4444-4abc-9def-0123456789ab"), r.getLegs().get(0).getJournalEntryId());
        assertEquals(LocalDateTime.of(2026, 3, 1, 10, 1), r.getLegs().get(0).getSettledAt());
    }

    // ---------- createRule ----------

    @Test
    void createRule201CaptorRecipientsFieldAssertCurrencyDefaultsIdr() {
        CreateSplitPaymentRuleRequest.RecipientDto second = recipientDto(null);
        second.setRecipientAccountId("acc-r2");
        second.setPercentage(new BigDecimal("40.00"));
        when(useCase.createRule(any(), any(), any(), any(), any())).thenReturn(ruleFixture());

        ResponseEntity<ApiResponse<SplitPaymentRuleResponse>> r =
                controller.createRule(ruleRequest("PERCENTAGE", List.of(recipientDto("MERCHANT"), second)));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/split-payments/rules/" + RULE_ID, r.getHeaders().getLocation().getPath());
        SplitPaymentRuleResponse body = r.getBody().getData();
        assertEquals(RULE_ID, body.getId());
        assertEquals("partner-1", body.getPartnerId());
        assertEquals("Default split", body.getRuleName());
        assertEquals("PERCENTAGE", body.getSplitType());
        assertEquals("IDR", body.getCurrency());
        assertTrue(body.isActive());
        assertEquals(LocalDateTime.of(2026, 1, 10, 9, 0), body.getCreatedAt());
        assertEquals(2, body.getRecipients().size());
        assertEquals("MERCHANT", body.getRecipients().get(0).getType());
        assertEquals(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"), body.getRecipients().get(0).getId());
        assertEquals("acc-r1", body.getRecipients().get(0).getRecipientAccountId());
        assertEquals("Seller", body.getRecipients().get(0).getRecipientLabel());
        assertEquals(new BigDecimal("0.00"), body.getRecipients().get(0).getFixedAmount());
        assertEquals(1, body.getRecipients().get(0).getPriority());
        assertNull(body.getRecipients().get(1).getType());
        assertEquals(UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed"), body.getRecipients().get(1).getId());
        assertEquals("acc-r2", body.getRecipients().get(1).getRecipientAccountId());
        assertEquals("Platform", body.getRecipients().get(1).getRecipientLabel());
        assertEquals(new BigDecimal("1000.00"), body.getRecipients().get(1).getFixedAmount());
        assertEquals(2, body.getRecipients().get(1).getPriority());

        ArgumentCaptor<List<SplitRecipient>> captor = ArgumentCaptor.forClass(List.class);
        verify(useCase).createRule(eq("partner-1"), eq("Default split"), eq(SplitType.PERCENTAGE),
                eq("IDR"), captor.capture());
        List<SplitRecipient> recipients = captor.getValue();
        assertEquals(2, recipients.size());
        assertEquals("acc-recip", recipients.get(0).getRecipientAccountId());
        assertEquals("Seller", recipients.get(0).getRecipientLabel());
        assertEquals(RecipientType.MERCHANT, recipients.get(0).getType());
        assertEquals(new BigDecimal("60.00"), recipients.get(0).getPercentage());
        assertEquals(1, recipients.get(0).getPriority());
        assertEquals(new BigDecimal("0.00"), recipients.get(0).getFixedAmount());
        assertNull(recipients.get(1).getType());
        assertEquals("acc-r2", recipients.get(1).getRecipientAccountId());
    }

    @Test
    void createRuleInvalidRecipientTypeIAEBeforeUseCase() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.createRule(ruleRequest("PERCENTAGE", List.of(recipientDto("BOGUS_RECIP")))));
        verifyNoInteractions(useCase);
    }

    @Test
    void createRuleLowercaseSplitTypeIAEUseCaseUntouched() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.createRule(ruleRequest("percentage", List.of(recipientDto("MERCHANT")))));
        verifyNoInteractions(useCase);
    }

    @Test
    void createRuleNullSplitTypeNpeUseCaseUntouched() {
        assertThrows(NullPointerException.class,
                () -> controller.createRule(ruleRequest(null, List.of(recipientDto("MERCHANT")))));
        verifyNoInteractions(useCase);
    }

    @Test
    void createRuleNullRecipientsNpeUseCaseUntouched() {
        assertThrows(NullPointerException.class,
                () -> controller.createRule(ruleRequest("PERCENTAGE", null)));
        verifyNoInteractions(useCase);
    }

    @Test
    void createRuleEmptyRecipientsAndBlankCurrencyPassThrough() {
        CreateSplitPaymentRuleRequest request = ruleRequest("FIXED", List.of());
        request.setCurrency("");
        when(useCase.createRule(any(), any(), any(), any(), any())).thenReturn(ruleFixture());

        controller.createRule(request);

        verify(useCase).createRule(eq("partner-1"), eq("Default split"), eq(SplitType.FIXED), eq(""),
                eq(List.of()));
    }

    // ---------- read endpoints + mapping guards ----------

    @Test
    void getRuleHappyMapping() {
        when(useCase.getRule(RULE_ID)).thenReturn(ruleFixture());

        ResponseEntity<ApiResponse<SplitPaymentRuleResponse>> resp = controller.getRule(RULE_ID);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        SplitPaymentRuleResponse body = resp.getBody().getData();

        assertEquals(RULE_ID, body.getId());
        assertEquals("PERCENTAGE", body.getSplitType());
        assertEquals("acc-r1", body.getRecipients().get(0).getRecipientAccountId());
        assertEquals(new BigDecimal("60.00"), body.getRecipients().get(0).getPercentage());
        assertNull(body.getRecipients().get(1).getType());
        verify(useCase).getRule(RULE_ID);
    }

    @Test
    void getRuleNullSplitTypeNpesAtName() {
        SplitPaymentRule rule = ruleFixture();
        rule.setSplitType(null);
        when(useCase.getRule(RULE_ID)).thenReturn(rule);

        assertThrows(NullPointerException.class, () -> controller.getRule(RULE_ID));
    }

    @Test
    void getRuleNullRecipientsBecomeEmptyList() {
        SplitPaymentRule rule = ruleFixture();
        rule.setRecipients(null);
        when(useCase.getRule(RULE_ID)).thenReturn(rule);

        assertEquals(List.of(), controller.getRule(RULE_ID).getBody().getData().getRecipients());
    }

    @Test
    void listRulesByPartnerTwoOrder() {
        SplitPaymentRule r2 = ruleFixture();
        r2.setId(UUID.randomUUID());
        r2.setRuleName("Second");
        when(useCase.getRulesByPartner("partner-1")).thenReturn(List.of(ruleFixture(), r2));

        ResponseEntity<ApiResponse<List<SplitPaymentRuleResponse>>> resp = controller.getRulesByPartner("partner-1");
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        List<SplitPaymentRuleResponse> body = resp.getBody().getData();

        assertEquals(2, body.size());
        assertEquals(RULE_ID, body.get(0).getId());
        assertEquals("Second", body.get(1).getRuleName());
        verify(useCase).getRulesByPartner("partner-1");
    }

    @Test
    void deactivateRule204NoContentBodyNull() {
        ResponseEntity<Void> r = controller.deactivateRule(RULE_ID);

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(useCase).deactivateRule(RULE_ID);
    }

    // ---------- execute ----------

    private ExecuteSplitPaymentRequest executeRequest(String ruleId) {
        ExecuteSplitPaymentRequest request = new ExecuteSplitPaymentRequest();
        request.setRuleId(ruleId);
        request.setPayerAccountId("payer-1");
        request.setPartnerId("partner-1");
        request.setTotalAmount(new BigDecimal("100000.00"));
        request.setCurrency(null);
        request.setExternalReferenceId("ext-1");
        request.setDescription("order payment");
        request.setIdempotencyKey("idem-1");
        request.setRecipients(null);
        return request;
    }

    @Test
    void executeRulePathIgnoresNullRecipientsCompetingFixture() {
        when(useCase.executeSplit(any(), any(), any(), any(), any(), any())).thenReturn(executionFixture());

        ResponseEntity<ApiResponse<SplitPaymentExecutionResponse>> r =
                controller.executeSplit(executeRequest(RULE_ID.toString()));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/split-payments/executions/" + EXECUTION_ID,
                r.getHeaders().getLocation().getPath());
        assertExecutionMapping(r.getBody().getData());
        verify(useCase).executeSplit(eq(RULE_ID), eq("payer-1"), eq(new BigDecimal("100000.00")),
                eq("ext-1"), eq("order payment"), eq("idem-1"));
        verify(useCase, never()).executeAdHocSplit(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void executeRulePathInvalidUuidIAEBeforeUseCase() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.executeSplit(executeRequest("not-a-uuid")));
        verifyNoInteractions(useCase);
    }

    @Test
    void executeAdHocBlankRuleIdCurrencyDefaultsRecipientsBuilt() {
        ExecuteSplitPaymentRequest request = executeRequest("  ");
        request.setRecipients(List.of(recipientDto("PLATFORM")));
        when(useCase.executeAdHocSplit(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(executionFixture());

        ResponseEntity<ApiResponse<SplitPaymentExecutionResponse>> r = controller.executeSplit(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        ArgumentCaptor<List<SplitRecipient>> captor = ArgumentCaptor.forClass(List.class);
        verify(useCase).executeAdHocSplit(eq("payer-1"), eq("partner-1"), eq(new BigDecimal("100000.00")),
                eq("IDR"), captor.capture(), eq("ext-1"), eq("order payment"), eq("idem-1"));
        assertEquals(RecipientType.PLATFORM, captor.getValue().get(0).getType());
        assertEquals("acc-recip", captor.getValue().get(0).getRecipientAccountId());
        verify(useCase, never()).executeSplit(any(), any(), any(), any(), any(), any());
    }

    @Test
    void executeAdHocInvalidRecipientTypeIAE() {
        ExecuteSplitPaymentRequest request = executeRequest(null);
        request.setRecipients(List.of(recipientDto("BOGUS")));
        assertThrows(IllegalArgumentException.class, () -> controller.executeSplit(request));
        verifyNoInteractions(useCase);
    }

    // ---------- execution reads / reverse ----------

    @Test
    void getExecutionHappyMapping() {
        when(useCase.getExecution(EXECUTION_ID)).thenReturn(executionFixture());

        ResponseEntity<ApiResponse<SplitPaymentExecutionResponse>> resp = controller.getExecution(EXECUTION_ID);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertExecutionMapping(resp.getBody().getData());
        verify(useCase).getExecution(EXECUTION_ID);
    }

    @Test
    void getExecutionNullStatusNpesAtName() {
        SplitPaymentExecution execution = executionFixture();
        execution.setStatus(null);
        when(useCase.getExecution(EXECUTION_ID)).thenReturn(execution);

        assertThrows(NullPointerException.class, () -> controller.getExecution(EXECUTION_ID));
    }

    @Test
    void getExecutionNullLegStatusNpesAtName() {
        SplitPaymentExecution execution = executionFixture();
        execution.getLegs().get(0).setStatus(null);
        when(useCase.getExecution(EXECUTION_ID)).thenReturn(execution);

        assertThrows(NullPointerException.class, () -> controller.getExecution(EXECUTION_ID));
    }

    @Test
    void getExecutionNullLegsBecomeEmptyList() {
        SplitPaymentExecution execution = executionFixture();
        execution.setLegs(null);
        when(useCase.getExecution(EXECUTION_ID)).thenReturn(execution);

        assertEquals(List.of(), controller.getExecution(EXECUTION_ID).getBody().getData().getLegs());
    }

    @Test
    void getExecutionsByPayerTwoOrder() {
        SplitPaymentExecution e2 = executionFixture();
        e2.setId(UUID.randomUUID());
        when(useCase.getExecutionsByPayer("payer-1")).thenReturn(List.of(executionFixture(), e2));

        ResponseEntity<ApiResponse<List<SplitPaymentExecutionResponse>>> resp =
                controller.getExecutionsByPayer("payer-1");
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        List<SplitPaymentExecutionResponse> body = resp.getBody().getData();

        assertEquals(2, body.size());
        assertEquals(EXECUTION_ID, body.get(0).getId());
        assertEquals(e2.getId(), body.get(1).getId());
        verify(useCase).getExecutionsByPayer("payer-1");
    }

    @Test
    void reverseCaptorReasonVerbatimIncludingNull() {
        when(useCase.reverseExecution(any(), any())).thenReturn(executionFixture());

        assertEquals(HttpStatus.OK,
                controller.reverseExecution(EXECUTION_ID, "chargeback").getStatusCode());
        verify(useCase).reverseExecution(EXECUTION_ID, "chargeback");

        controller.reverseExecution(EXECUTION_ID, null);
        verify(useCase).reverseExecution(EXECUTION_ID, null);
    }

    @Test
    void useCaseExceptionPropagatesSameInstance() {
        RuntimeException boom = new RuntimeException("db down");
        doThrow(boom).when(useCase).getRule(RULE_ID);

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> controller.getRule(RULE_ID));
        assertSame(boom, thrown);
    }
}
