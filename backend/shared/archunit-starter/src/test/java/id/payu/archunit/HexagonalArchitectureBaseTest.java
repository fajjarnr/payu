package id.payu.archunit;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract pins for the {@link HexagonalArchitectureTest} base class
 * (loop 86) — deliberately does NOT extend it (that would inherit nine
 * @ArchTest fields with no @AnalyzeClasses here). Rule semantics live
 * in HexagonalArchitectureRulesTest; this pins the wiring: which
 * factory each field is bound to (description keywords distinguish
 * look-alike bindings — field useCasesShouldBeTransactional is bound
 * to the state-modifying factory, not the strict one) and the
 * importClasses helper behavior.
 *
 * <p>Ticketed, not asserted: HexagonalArchitectureRules.allRules()
 * diverges from these bindings (8 entries, strict transactional
 * factory, omits httpClientsOnlyInClientAdapters) —
 * ARCHUNIT-ALLRULES-DIVERGENCE-001.
 */
class HexagonalArchitectureBaseTest {

    /** Exact field-name -> description-keyword bindings, in declaration order. */
    private static final Map<String, String> EXPECTED_BINDINGS = Map.ofEntries(
            Map.entry("domainShouldNotDependOnInfrastructure", "framework-independent"),
            Map.entry("domainShouldNotDependOnApplication", "inner core"),
            Map.entry("applicationShouldOnlyAccessRepositoriesThroughPorts", "Port interfaces"),
            Map.entry("adaptersShouldNotLeakIntoDomain", "not leak into domain"),
            Map.entry("useCasesShouldBeTransactional", "State-modifying"),
            Map.entry("repositoriesShouldNotReturnEntities", "not JPA entities"),
            Map.entry("portsShouldBeInterfaces", "should be interfaces"),
            Map.entry("jpaEntitiesShouldBeInInfrastructure", "JPA entities are infrastructure"),
            Map.entry("httpClientsOnlyInClientAdapters", "GRPC-021"));

    private List<Field> archRuleFields() {
        List<Field> fields = new ArrayList<>();
        for (Field field : HexagonalArchitectureTest.class.getDeclaredFields()) {
            if (ArchRule.class.isAssignableFrom(field.getType())) {
                fields.add(field);
            }
        }
        return fields;
    }

    @Test
    void exactlyNineStaticFinalArchTestFieldsWithExpectedNames() {
        List<Field> fields = archRuleFields();

        assertThat(fields).hasSize(9);
        assertThat(fields).extracting(Field::getName)
                .containsExactlyInAnyOrder(EXPECTED_BINDINGS.keySet().toArray(String[]::new));
        for (Field field : fields) {
            assertThat(Modifier.isStatic(field.getModifiers())).as(field.getName()).isTrue();
            assertThat(Modifier.isFinal(field.getModifiers())).as(field.getName()).isTrue();
            assertThat(field.isAnnotationPresent(ArchTest.class)).as(field.getName()).isTrue();
        }
    }

    @Test
    void eachFieldIsBoundToItsNamedFactoryByDescription() throws Exception {
        for (Field field : archRuleFields()) {
            Object value = field.get(null);
            assertThat(value).as(field.getName()).isNotNull();
            ArchRule rule = (ArchRule) value;
            assertThat(rule.getDescription())
                    .as(field.getName())
                    .contains(EXPECTED_BINDINGS.get(field.getName()));
        }
    }

    @Test
    void stateModifyingBindingDistinguishedFromStrictFactory() throws Exception {
        Field field = HexagonalArchitectureTest.class.getDeclaredField("useCasesShouldBeTransactional");
        ArchRule bound = (ArchRule) field.get(null);
        ArchRule strict = HexagonalArchitectureRules.useCasesShouldBeTransactional();

        assertThat(bound.getDescription()).contains("State-modifying");
        assertThat(bound.getDescription()).isNotEqualTo(strict.getDescription());
    }

    private static List<String> classNames(JavaClasses classes) {
        return classes.stream().map(JavaClass::getName).collect(Collectors.toList());
    }

    @Test
    void importClassesFindsMainClassesAndExcludesTests() {
        List<String> names = classNames(HexagonalArchitectureTest.importClasses("id.payu.archunit"));

        assertThat(names).anySatisfy(n -> assertThat(n).contains("HexagonalArchitectureRules"));
        assertThat(names).anySatisfy(n -> assertThat(n).contains("HexagonalArchitectureTest"));
        assertThat(names).noneSatisfy(n -> assertThat(n).contains("HexagonalArchitectureRulesTest"));
    }

    @Test
    void importClassesVarargsEmptyIncludesTestsNonEmptyExcludes() {
        List<String> withTests = classNames(
                HexagonalArchitectureTest.importClasses("id.payu.archunit", new ImportOption[0]));
        List<String> withoutTests = classNames(HexagonalArchitectureTest.importClasses(
                "id.payu.archunit", ImportOption.Predefined.DO_NOT_INCLUDE_TESTS));

        assertThat(withTests).anySatisfy(n -> assertThat(n).contains("HexagonalArchitectureRulesTest"));
        assertThat(withoutTests).noneSatisfy(n -> assertThat(n).contains("HexagonalArchitectureRulesTest"));
    }
}
