package id.payu.dispute.application.service;

import id.payu.dispute.domain.model.Chargeback;
import id.payu.dispute.domain.model.ChargebackStatus;
import id.payu.dispute.domain.port.out.ChargebackPersistencePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ChargebackService (first tests for this class).
 *
 * <p>Plain instantiation with a mocked persistence port, following the
 * DisputeServiceTest precedent in this module: no Spring context.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ChargebackService Tests")
class ChargebackServiceTest {

    @Mock
    private ChargebackPersistencePort persistencePort;

    private ChargebackService chargebackService;

    private static final UUID TRANSACTION_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440010");
    private static final UUID CUSTOMER_ID = UUID.fromString("660e8400-e29b-41d4-a716-446655440011");
    private static final UUID MERCHANT_ID = UUID.fromString("770e8400-e29b-41d4-a716-446655440012");
    private static final UUID CHARGEBACK_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440013");
    private static final BigDecimal AMOUNT = new BigDecimal("75000.00");
    private static final String CURRENCY = "IDR";
    private static final String REASON = "Goods not received";
    private static final String SCHEME_CASE_ID = "CB-2026-001";

    @BeforeEach
    void setUp() {
        chargebackService = new ChargebackService(persistencePort);
    }

    private Chargeback chargebackInStatus(ChargebackStatus status) {
        return Chargeback.builder()
                .id(CHARGEBACK_ID)
                .transactionId(TRANSACTION_ID)
                .customerId(CUSTOMER_ID)
                .merchantId(MERCHANT_ID)
                .amount(AMOUNT)
                .currency(CURRENCY)
                .reason(REASON)
                .status(status)
                .build();
    }

    private void saveReturnsArgument() {
        when(persistencePort.save(any(Chargeback.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("create delegates domain validation and persists an OPEN chargeback")
    void createPersistsOpenChargeback() {
        saveReturnsArgument();

        Chargeback result = chargebackService.create(
                TRANSACTION_ID, CUSTOMER_ID, MERCHANT_ID, AMOUNT, CURRENCY, REASON);

        assertThat(result.getStatus()).isEqualTo(ChargebackStatus.OPEN);
        assertThat(result.getTransactionId()).isEqualTo(TRANSACTION_ID);
        assertThat(result.getCustomerId()).isEqualTo(CUSTOMER_ID);
        assertThat(result.getMerchantId()).isEqualTo(MERCHANT_ID);
        assertThat(result.getAmount()).isEqualByComparingTo(AMOUNT);
        assertThat(result.getId()).isNotNull();
        assertThat(result.getCreatedAt()).isNotNull();
        verify(persistencePort).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("create with non-positive amount is rejected before save")
    void createRejectsNonPositiveAmountBeforeSave() {
        assertThatThrownBy(() -> chargebackService.create(
                TRANSACTION_ID, CUSTOMER_ID, MERCHANT_ID, BigDecimal.ZERO, CURRENCY, REASON))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be positive");
        verify(persistencePort, never()).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("create with null transaction id is rejected before save")
    void createRejectsNullTransactionIdBeforeSave() {
        assertThatThrownBy(() -> chargebackService.create(
                null, CUSTOMER_ID, MERCHANT_ID, AMOUNT, CURRENCY, REASON))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction ID cannot be null");
        verify(persistencePort, never()).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("submit moves OPEN to SUBMITTED, records scheme case id, and saves")
    void submitTransitionsOpenToSubmitted() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.OPEN)));
        saveReturnsArgument();

        Chargeback result = chargebackService.submit(CHARGEBACK_ID, SCHEME_CASE_ID);

        assertThat(result.getStatus()).isEqualTo(ChargebackStatus.SUBMITTED);
        assertThat(result.getSchemeCaseId()).isEqualTo(SCHEME_CASE_ID);
        assertThat(result.getSubmittedAt()).isNotNull();
        verify(persistencePort).save(result);
    }

    @Test
    @DisplayName("submit on unknown id throws IllegalArgumentException and never saves")
    void submitUnknownIdThrowsAndNeverSaves() {
        when(persistencePort.findById(CHARGEBACK_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> chargebackService.submit(CHARGEBACK_ID, SCHEME_CASE_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Chargeback not found: " + CHARGEBACK_ID);
        verify(persistencePort, never()).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("submit from a non-OPEN status surfaces IllegalStateException and never saves")
    void submitFromWrongStatusThrowsAndNeverSaves() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.SUBMITTED)));

        assertThatThrownBy(() -> chargebackService.submit(CHARGEBACK_ID, SCHEME_CASE_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot submit chargeback in status: SUBMITTED");
        verify(persistencePort, never()).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("startReview moves SUBMITTED to UNDER_REVIEW and saves")
    void startReviewTransitionsSubmittedToUnderReview() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.SUBMITTED)));
        saveReturnsArgument();

        Chargeback result = chargebackService.startReview(CHARGEBACK_ID);

        assertThat(result.getStatus()).isEqualTo(ChargebackStatus.UNDER_REVIEW);
        assertThat(result.getUnderReviewAt()).isNotNull();
        verify(persistencePort).save(result);
    }

    @Test
    @DisplayName("accept moves UNDER_REVIEW to ACCEPTED and saves")
    void acceptTransitionsUnderReviewToAccepted() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.UNDER_REVIEW)));
        saveReturnsArgument();

        Chargeback result = chargebackService.accept(CHARGEBACK_ID);

        assertThat(result.getStatus()).isEqualTo(ChargebackStatus.ACCEPTED);
        assertThat(result.getAcceptedAt()).isNotNull();
        verify(persistencePort).save(result);
    }

    @Test
    @DisplayName("accept on unknown id throws IllegalArgumentException and never saves")
    void acceptUnknownIdThrowsAndNeverSaves() {
        when(persistencePort.findById(CHARGEBACK_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> chargebackService.accept(CHARGEBACK_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Chargeback not found: " + CHARGEBACK_ID);
        verify(persistencePort, never()).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("reject from SUBMITTED records the reason and saves")
    void rejectFromSubmittedRecordsReason() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.SUBMITTED)));
        saveReturnsArgument();

        Chargeback result = chargebackService.reject(CHARGEBACK_ID, "Insufficient evidence");

        assertThat(result.getStatus()).isEqualTo(ChargebackStatus.REJECTED);
        assertThat(result.getRejectionReason()).isEqualTo("Insufficient evidence");
        assertThat(result.getRejectedAt()).isNotNull();
        verify(persistencePort).save(result);
    }

    @Test
    @DisplayName("reject with blank reason is rejected before save")
    void rejectWithBlankReasonThrowsAndNeverSaves() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.UNDER_REVIEW)));

        assertThatThrownBy(() -> chargebackService.reject(CHARGEBACK_ID, " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Rejection reason cannot be null or empty");
        verify(persistencePort, never()).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("reverse moves ACCEPTED to REVERSED and saves")
    void reverseTransitionsAcceptedToReversed() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.ACCEPTED)));
        saveReturnsArgument();

        Chargeback result = chargebackService.reverse(CHARGEBACK_ID);

        assertThat(result.getStatus()).isEqualTo(ChargebackStatus.REVERSED);
        assertThat(result.getReversedAt()).isNotNull();
        verify(persistencePort).save(result);
    }

    @Test
    @DisplayName("close moves REVERSED to CLOSED and saves")
    void closeTransitionsReversedToClosed() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.REVERSED)));
        saveReturnsArgument();

        Chargeback result = chargebackService.close(CHARGEBACK_ID);

        assertThat(result.getStatus()).isEqualTo(ChargebackStatus.CLOSED);
        assertThat(result.getClosedAt()).isNotNull();
        verify(persistencePort).save(result);
    }

    @Test
    @DisplayName("close from OPEN surfaces IllegalStateException and never saves")
    void closeFromOpenThrowsAndNeverSaves() {
        when(persistencePort.findById(CHARGEBACK_ID))
                .thenReturn(Optional.of(chargebackInStatus(ChargebackStatus.OPEN)));

        assertThatThrownBy(() -> chargebackService.close(CHARGEBACK_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot close chargeback in status: OPEN");
        verify(persistencePort, never()).save(any(Chargeback.class));
    }

    @Test
    @DisplayName("getByStatus upper-cases the input before delegating to the port")
    void getByStatusUpperCasesInput() {
        List<Chargeback> expected = List.of(chargebackInStatus(ChargebackStatus.UNDER_REVIEW));
        when(persistencePort.findByStatus(ChargebackStatus.UNDER_REVIEW)).thenReturn(expected);

        List<Chargeback> result = chargebackService.getByStatus("under_review");

        assertThat(result).isSameAs(expected);
        verify(persistencePort).findByStatus(ChargebackStatus.UNDER_REVIEW);
    }

    @Test
    @DisplayName("getByStatus with an unknown status string throws IllegalArgumentException and never delegates")
    void getByStatusUnknownStringThrowsAndNeverDelegates() {
        assertThatThrownBy(() -> chargebackService.getByStatus("bogus"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(persistencePort, never()).findByStatus(any(ChargebackStatus.class));
    }

    @Test
    @DisplayName("getById returns the port result verbatim")
    void getByIdDelegatesToPort() {
        Chargeback expected = chargebackInStatus(ChargebackStatus.OPEN);
        when(persistencePort.findById(CHARGEBACK_ID)).thenReturn(Optional.of(expected));

        Optional<Chargeback> result = chargebackService.getById(CHARGEBACK_ID);

        assertThat(result).containsSame(expected);
    }

    @Test
    @DisplayName("getAll returns the port result verbatim")
    void getAllDelegatesToPort() {
        List<Chargeback> expected = List.of(chargebackInStatus(ChargebackStatus.OPEN));
        when(persistencePort.findAll()).thenReturn(expected);

        List<Chargeback> result = chargebackService.getAll();

        assertThat(result).isSameAs(expected);
    }

    @Test
    @DisplayName("getByCustomer returns the port result verbatim")
    void getByCustomerDelegatesToPort() {
        List<Chargeback> expected = List.of(chargebackInStatus(ChargebackStatus.OPEN));
        when(persistencePort.findByCustomerId(CUSTOMER_ID)).thenReturn(expected);

        List<Chargeback> result = chargebackService.getByCustomer(CUSTOMER_ID);

        assertThat(result).isSameAs(expected);
    }
}
