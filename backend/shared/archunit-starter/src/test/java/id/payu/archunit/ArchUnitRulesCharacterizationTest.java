package id.payu.archunit;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import id.payu.archunit.conditions.TransactionalMethodCondition;
import id.payu.archunit.fixtures.domain.model.AggregateWithId;
import id.payu.archunit.fixtures.domain.model.JpaAnnotatedEntity;
import id.payu.archunit.fixtures.domain.model.AccountDetails;
import id.payu.archunit.fixtures.domain.model.SomethingEntity;
import id.payu.archunit.fixtures.domain.model.UserId;
import id.payu.archunit.fixtures.domain.service.TransferDomainService;
import id.payu.archunit.fixtures.executor.InstanceExecutorHolder;
import id.payu.archunit.fixtures.executor.StaticExecutorHolder;
import id.payu.archunit.fixtures.port.in.TransferUseCase;
import id.payu.archunit.fixtures.port.out.AccountRepositoryPort;
import id.payu.archunit.fixtures.tx.SpringTxFixtures;
import id.payu.archunit.predicates.DomainClassPredicate;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Behavioral characterization of ThreadPoolRules, DomainClassPredicate
 * and TransactionalMethodCondition (loop 55) via imported fixtures.
 * SensitiveFieldRules is deliberately NOT covered here: gate found a
 * token-normalization bug + silent-null hole needing its own fix loop
 * (recorded in L-574).
 */
class ArchUnitRulesCharacterizationTest {

    private final ClassFileImporter importer = new ClassFileImporter();

    @Test
    void staticExecutorFieldViolatesThreadPoolRule() {
        JavaClasses classes = importer.importClasses(StaticExecutorHolder.class);
        assertThatThrownBy(() -> ThreadPoolRules.NO_STATIC_UNMANAGED_EXECUTORS.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("StaticExecutorHolder");
    }

    @Test
    void instanceExecutorFieldPassesThreadPoolRule() {
        JavaClasses classes = importer.importClasses(InstanceExecutorHolder.class);
        assertThatCode(() -> ThreadPoolRules.NO_STATIC_UNMANAGED_EXECUTORS.check(classes))
                .doesNotThrowAnyException();
    }

    @Test
    void domainEntityPredicateDistinguishesJpaAndEntitySuffix() {
        JavaClasses classes = importer.importClasses(
                AccountDetails.class, JpaAnnotatedEntity.class, SomethingEntity.class);
        var predicate = DomainClassPredicate.areDomainEntities();

        assertThat(predicate.test(classes.get(AccountDetails.class.getName()))).isTrue();
        assertThat(predicate.test(classes.get(JpaAnnotatedEntity.class.getName()))).isFalse();
        assertThat(predicate.test(classes.get(SomethingEntity.class.getName()))).isFalse();
    }

    @Test
    void valueObjectPredicateUsesNameSuffixOnly() {
        JavaClasses classes = importer.importClasses(UserId.class, AccountDetails.class);
        var predicate = DomainClassPredicate.areValueObjects();

        assertThat(predicate.test(classes.get(UserId.class.getName()))).isTrue();
        assertThat(predicate.test(classes.get(AccountDetails.class.getName()))).isFalse();
    }

    @Test
    void aggregateRootPredicateRequiresGetIdMethod() {
        JavaClasses classes = importer.importClasses(AggregateWithId.class, AccountDetails.class);
        var predicate = DomainClassPredicate.areAggregateRoots();

        assertThat(predicate.test(classes.get(AggregateWithId.class.getName()))).isTrue();
        assertThat(predicate.test(classes.get(AccountDetails.class.getName()))).isFalse();
    }

    @Test
    void domainServicePredicateRequiresServicePackageAndSuffix() {
        JavaClasses classes = importer.importClasses(TransferDomainService.class, AccountDetails.class);
        var predicate = DomainClassPredicate.areDomainServices();

        assertThat(predicate.test(classes.get(TransferDomainService.class.getName()))).isTrue();
        assertThat(predicate.test(classes.get(AccountDetails.class.getName()))).isFalse();
    }

    @Test
    void portPredicatesDistinguishInputAndOutput() {
        JavaClasses classes = importer.importClasses(
                TransferUseCase.class, AccountRepositoryPort.class, AccountDetails.class);
        JavaClass inputPort = classes.get(TransferUseCase.class.getName());
        JavaClass outputPort = classes.get(AccountRepositoryPort.class.getName());
        JavaClass plain = classes.get(AccountDetails.class.getName());

        assertThat(DomainClassPredicate.arePorts().test(inputPort)).isTrue();
        assertThat(DomainClassPredicate.areInputPorts().test(inputPort)).isTrue();
        assertThat(DomainClassPredicate.areOutputPorts().test(inputPort)).isFalse();
        assertThat(DomainClassPredicate.areOutputPorts().test(outputPort)).isTrue();
        assertThat(DomainClassPredicate.areInputPorts().test(outputPort)).isFalse();
        assertThat(DomainClassPredicate.arePorts().test(plain)).isFalse();
    }

    @Test
    void transactionalConditionFlagsUnannotatedAndReadOnlyWhenNotAllowed() {
        JavaClasses classes = importer.importClasses(SpringTxFixtures.class);
        ArchRule rule = methods().should(new TransactionalMethodCondition(false));

        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("notTransactional")
                .hasMessageContaining("readOnly");
    }

    @Test
    void transactionalConditionAllowsReadOnlyWhenFlagSet() {
        JavaClasses classes = importer.importClasses(SpringTxFixtures.class);
        ArchRule rule = methods().should(new TransactionalMethodCondition(true));

        AssertionError error = org.junit.jupiter.api.Assertions.assertThrows(AssertionError.class,
                () -> rule.check(classes));
        assertThat(error.getMessage()).contains("notTransactional").doesNotContain(".readOnly has");
    }

}
