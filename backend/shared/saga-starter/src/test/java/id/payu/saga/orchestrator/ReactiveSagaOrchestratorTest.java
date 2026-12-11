package id.payu.saga.orchestrator;

import id.payu.saga.entity.SagaInstance;
import id.payu.saga.model.SagaResult;
import id.payu.saga.model.SagaState;
import id.payu.saga.model.SagaStep;
import id.payu.saga.model.StepResult;
import id.payu.saga.repository.SagaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link ReactiveSagaOrchestrator} (loop 69) — the
 * reactive twin of SagaOrchestrator (tested sync-side). Mock repository
 * returns one shared SagaInstance per test; actions/compensations record
 * into thread-safe markers (execution hops to boundedElastic).
 *
 * <p>Failure-path cases (3/4/6) were RED before the takeWhile->takeUntil
 * fix: Flux.takeWhile drops the failing element, so compensation never
 * ran and failures completed toward COMPLETED.
 */
@DisplayName("ReactiveSagaOrchestrator")
class ReactiveSagaOrchestratorTest {

    static class TestOrchestrator extends ReactiveSagaOrchestrator<String> {
        TestOrchestrator(SagaRepository repository, String sagaType, List<SagaStep<String>> steps) {
            super(repository);
            initialize(sagaType, steps);
        }
    }

    private SagaRepository repository;
    private SagaInstance instance;

    @BeforeEach
    void setUp() {
        repository = mock(SagaRepository.class);
        instance = SagaInstance.create("test-type", SagaState.STARTED.name(), Map.of());
        instance.setSagaId("saga-test-id");
        when(repository.save(any(SagaInstance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(repository.findBySagaId(anyString())).thenReturn(Optional.of(instance));
    }

    private SagaStep<String> step(String name,
                                  java.util.function.Function<String, StepResult<String>> action) {
        return SagaStep.<String>builder().name(name).action(action).build();
    }

    private SagaStep<String> stepWithCompensation(String name,
                                                  java.util.function.Function<String, StepResult<String>> action,
                                                  java.util.function.Function<String, StepResult<String>> compensation) {
        return SagaStep.<String>builder().name(name).action(action).compensation(compensation).build();
    }

    @Test
    @DisplayName("happy path threads data through steps and completes")
    void happyPathCompletesWithThreadedData() {
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(
                step("step1", data -> StepResult.success(data + "-a")),
                step("step2", data -> StepResult.success(data + "-b"))));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> {
                    assertThat(result.isSuccess()).isTrue();
                    assertThat(result.getFinalState()).isEqualTo(SagaState.COMPLETED);
                    assertThat(result.getData()).isEqualTo("start-a-b");
                    assertThat(result.getSagaId()).isEqualTo("saga-test-id");
                })
                .verifyComplete();
        assertThat(instance.getCurrentState()).isEqualTo(SagaState.COMPLETED.name());
    }

    @Test
    @DisplayName("precondition-false step is skipped without failing the saga")
    void preconditionSkipStillCompletes() {
        AtomicInteger step2Invocations = new AtomicInteger();
        SagaStep<String> guarded = SagaStep.<String>builder()
                .name("guarded")
                .action(data -> {
                    step2Invocations.incrementAndGet();
                    return StepResult.success(data + "-guarded");
                })
                .precondition(data -> false)
                .build();
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(
                step("step1", data -> StepResult.success(data + "-a")), guarded));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> {
                    assertThat(result.getFinalState()).isEqualTo(SagaState.COMPLETED);
                    assertThat(result.getData()).isEqualTo("start-a");
                })
                .verifyComplete();
        assertThat(step2Invocations.get()).isZero();
    }

    @Test
    @DisplayName("triggering failure compensates executed steps in reverse order")
    void failureCompensatesInReverseOrder() {
        List<String> compensations = new CopyOnWriteArrayList<>();
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(
                stepWithCompensation("step1",
                        data -> StepResult.success(data + "-a"),
                        data -> {
                            compensations.add("comp1");
                            return StepResult.success(data);
                        }),
                stepWithCompensation("step2",
                        data -> StepResult.success(data + "-b"),
                        data -> {
                            compensations.add("comp2");
                            return StepResult.success(data);
                        }),
                stepWithCompensation("step3",
                        data -> StepResult.failure(data, "step3 boom"),
                        data -> {
                            compensations.add("comp3");
                            return StepResult.success(data);
                        })));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> {
                    assertThat(result.getFinalState()).isEqualTo(SagaState.COMPENSATED);
                    assertThat(result.isCompensated()).isTrue();
                    assertThat(result.getData()).isNull();
                })
                .verifyComplete();
        assertThat(compensations).containsExactly("comp2", "comp1");
    }

    @Test
    @DisplayName("failure with missing instance remaps to STEP_FAILURE failure result")
    void failureWithoutInstanceRemapsToStepFailure() {
        when(repository.findBySagaId(anyString())).thenReturn(Optional.empty());
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(
                step("step1", data -> StepResult.failure(data, "step1 boom"))));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> {
                    assertThat(result.getFinalState()).isEqualTo(SagaState.FAILED);
                    assertThat(result.getErrorStep()).isEqualTo("STEP_FAILURE");
                    assertThat(result.getErrorMessage()).isEqualTo("step1 boom");
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("step retrying twice then succeeding completes with threaded data")
    void retryEventuallySucceeds() {
        AtomicInteger attempts = new AtomicInteger();
        SagaStep<String> flaky = SagaStep.<String>builder()
                .name("flaky")
                .action(data -> {
                    if (attempts.incrementAndGet() < 3) {
                        throw new RuntimeException("transient");
                    }
                    return StepResult.success(data + "-recovered");
                })
                .maxRetries(3)
                .retryDelay(Duration.ofMillis(1))
                .build();
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(flaky));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> {
                    assertThat(result.getFinalState()).isEqualTo(SagaState.COMPLETED);
                    assertThat(result.getData()).isEqualTo("start-recovered");
                })
                .verifyComplete();
        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    @DisplayName("retries exhausted with no executed steps ends COMPENSATED (diverges from sync FAILED)")
    void retriesExhaustedCompensatesVacuously() {
        AtomicInteger attempts = new AtomicInteger();
        SagaStep<String> alwaysFails = SagaStep.<String>builder()
                .name("alwaysFails")
                .action(data -> {
                    attempts.incrementAndGet();
                    throw new RuntimeException("still down");
                })
                .maxRetries(1)
                .retryDelay(Duration.ofMillis(1))
                .build();
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(alwaysFails));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> assertThat(result.getFinalState()).isEqualTo(SagaState.COMPENSATED))
                .verifyComplete();
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("creation failure surfaces as EXECUTION failure result")
    void creationFailureHandledAsExecutionError() {
        when(repository.findBySagaId(anyString())).thenReturn(Optional.empty());
        when(repository.save(any(SagaInstance.class))).thenThrow(new RuntimeException("db down"));
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(
                step("step1", data -> StepResult.success(data))));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> {
                    assertThat(result.getFinalState()).isEqualTo(SagaState.FAILED);
                    assertThat(result.getErrorStep()).isEqualTo("EXECUTION");
                    assertThat(result.getErrorMessage()).isEqualTo("db down");
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("non-critical failure continues execution and completes")
    void nonCriticalFailureContinuesToCompletion() {
        TestOrchestrator orchestrator = new TestOrchestrator(repository, "test-type", List.of(
                step("step1", data -> StepResult.success(data + "-a")),
                step("step2", data -> StepResult.nonCriticalFailure(data, "skip me")),
                step("step3", data -> StepResult.success(data + "-c"))));

        StepVerifier.create(orchestrator.executeWithId("saga-test-id", "start"))
                .assertNext(result -> {
                    assertThat(result.getFinalState()).isEqualTo(SagaState.COMPLETED);
                    assertThat(result.getData()).isEqualTo("start-a-c");
                })
                .verifyComplete();
    }
}
