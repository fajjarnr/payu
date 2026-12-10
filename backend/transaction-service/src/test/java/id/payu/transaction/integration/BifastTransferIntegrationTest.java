package id.payu.transaction.integration;

import id.payu.outbox.repository.OutboxRepository;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.adapter.persistence.repository.TransactionJpaRepository;
import id.payu.transaction.application.cqrs.command.InitiateTransferCommand;
import id.payu.transaction.application.cqrs.command.InitiateTransferCommandHandler;
import id.payu.transaction.application.cqrs.command.InitiateTransferCommandResult;
import id.payu.transaction.config.TestcontainersConfig;
import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.application.service.AuthorizationService;
import id.payu.transaction.domain.port.out.BifastServicePort;
import id.payu.transaction.domain.port.out.RgsServicePort;
import id.payu.transaction.domain.port.out.SknServicePort;
import id.payu.transaction.domain.port.out.WalletServicePort;
import id.payu.transaction.interfaces.dto.TransactionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * QAMVP-009: BI-FAST transfer journey against real PostgreSQL (Testcontainers).
 * Persistence + transactional outbox are real; wallet/bifast/authorization
 * ports are mocked (external systems).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"payu.grpc.server.port=0", "spring.jpa.hibernate.ddl-auto=none"})
@Import(TestcontainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("QAMVP-009 — BI-FAST transfer journey (real PostgreSQL + outbox)")
class BifastTransferIntegrationTest {

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        // App binds spring.datasource.primary.hikari.*; plain spring.datasource.url is ignored.
        registry.add("spring.datasource.primary.hikari.jdbc-url", () -> {
            if (!TestcontainersConfig.POSTGRESQL.isRunning()) {
                TestcontainersConfig.POSTGRESQL.start();
            }
            return TestcontainersConfig.POSTGRESQL.getJdbcUrl();
        });
        registry.add("spring.datasource.primary.hikari.username", TestcontainersConfig.POSTGRESQL::getUsername);
        registry.add("spring.datasource.primary.hikari.password", TestcontainersConfig.POSTGRESQL::getPassword);
        registry.add("spring.datasource.primary.hikari.driver-class-name", () -> "org.postgresql.Driver");
    }

    @org.junit.jupiter.api.BeforeEach
    void allowVelocity() {
        // No Redis in IT: VelocityGuard is fail-secure (deny on outage), so
        // stub the allow path; velocity behavior itself is unit-tested.
        org.mockito.Mockito.when(velocityGuard.isAllowed(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(true);
        // Analytics scoring unavailable in IT: real adapter fails closed to
        // HOLD (score 80); stub low risk so the transfer path proceeds.
        org.mockito.Mockito.when(riskEvaluationPort.score(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(10);
    }

    @Autowired
    private InitiateTransferCommandHandler handler;

    @Autowired
    private TransactionJpaRepository transactionJpaRepository;

    @Autowired
    private OutboxRepository outboxRepository;

    @MockitoBean
    private WalletServicePort walletServicePort;

    @MockitoBean
    private BifastServicePort bifastServicePort;

    @MockitoBean
    private SknServicePort sknServicePort;

    @MockitoBean
    private id.payu.transaction.application.service.VelocityGuard velocityGuard;

    @MockitoBean
    private id.payu.transaction.domain.port.out.RiskEvaluationPort riskEvaluationPort;

    @MockitoBean
    private RgsServicePort rgsServicePort;

    @MockitoBean
    private AuthorizationService authorizationService;

    private InitiateTransferCommand command() {
        return new InitiateTransferCommand(
                UUID.randomUUID(), "0123456789", Money.idr("100000"), "test bifast",
                TransactionType.BIFAST_TRANSFER, "123456", "device-1",
                UUID.randomUUID().toString(), UUID.randomUUID().toString(), "011");
    }

    @Test
    @DisplayName("BI-FAST transfer persists transaction + outbox event atomically")
    void bifastTransferPersistsTransactionAndOutbox() throws Exception {
        when(walletServicePort.reserveBalance(any(), any(), any()))
                .thenReturn(id.payu.transaction.interfaces.dto.ReserveBalanceResponse.builder()
                        .reservationId("res-bi-fast").status("RESERVED").build());
        when(bifastServicePort.initiateTransfer(any()))
                .thenReturn(id.payu.transaction.interfaces.dto.BifastTransferResponse.builder()
                        .referenceNumber("BIFAST-1").status("RESERVED").build());

        InitiateTransferCommandResult result = handler.handle(command());

        assertThat(result).isNotNull();
        TransactionEntity saved = transactionJpaRepository.findById(result.transactionId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.PENDING);
        assertThat(saved.getReservationId()).isEqualTo("res-bi-fast");

        assertThat(outboxRepository.findByAggregateId(result.transactionId().toString()))
                .as("BI-FAST transfer must publish exactly one outbox event")
                .hasSize(1);
    }

    @Test
    @DisplayName("BI-FAST provider failure compensates reservation and marks failed")
    void bifastFailureCompensatesAndMarksFailed() throws Exception {
        when(walletServicePort.reserveBalance(any(), any(), any()))
                .thenReturn(id.payu.transaction.interfaces.dto.ReserveBalanceResponse.builder()
                        .reservationId("res-fail").status("RESERVED").build());
        when(bifastServicePort.initiateTransfer(any()))
                .thenThrow(new RuntimeException("BI-FAST network down"));

        InitiateTransferCommandResult result = handler.handle(command());

        TransactionEntity saved = transactionJpaRepository.findById(result.transactionId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.FAILED);
        org.mockito.Mockito.verify(walletServicePort).releaseBalance(
                any(), any(), org.mockito.ArgumentMatchers.eq("res-fail"), any());
    }
}
