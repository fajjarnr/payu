package id.payu.api.common.openapi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of {@link FilterParameter} factories (loop 82).
 * StringSchema casts follow the loop-76 PaginationParameterTest
 * precedent: swagger fluent setters return Schema, getExample() is
 * declared Object (runtime String here).
 */
class FilterParameterTest {

    private StringSchema schema(Parameter param) {
        return (StringSchema) param.getSchema();
    }

    private void assertQueryParam(Parameter param, String name, String description) {
        assertThat(param.getName()).isEqualTo(name);
        assertThat(param.getIn()).isEqualTo("query");
        assertThat(param.getDescription()).isEqualTo(description);
        assertThat(param.getRequired()).isFalse();
    }

    @Test
    void searchParamDefaultCustomAndEmptyDescriptions() {
        assertQueryParam(FilterParameter.searchParam(null), "search",
                "Search term for filtering results");
        assertQueryParam(FilterParameter.searchParam("custom desc"), "search", "custom desc");
        // != null check, not blank check: empty description preserved verbatim.
        assertQueryParam(FilterParameter.searchParam(""), "search", "");

        assertThat(schema(FilterParameter.searchParam(null)).getExample()).isEqualTo("john");
    }

    @Test
    void statusParamEmptyVarargsExamplesActiveWithEmptyEnum() {
        Parameter param = FilterParameter.statusParam();

        assertQueryParam(param, "status", "Filter by status");
        assertThat(schema(param).getExample()).isEqualTo("ACTIVE");
        assertThat(schema(param).getEnum()).isEqualTo(List.of());
    }

    @Test
    void statusParamValuesExampleIsFirstValue() {
        Parameter param = FilterParameter.statusParam("X", "Y");

        assertThat(schema(param).getExample()).isEqualTo("X");
        assertThat(schema(param).getEnum()).containsExactly("X", "Y");
    }

    @Test
    void dateParamsCarryFormatAndExamples() {
        Parameter start = FilterParameter.startDateParam();
        assertQueryParam(start, "startDate", "Filter by start date (ISO 8601 format)");
        assertThat(schema(start).getFormat()).isEqualTo("date");
        assertThat(schema(start).getExample()).isEqualTo("2026-01-01");

        Parameter end = FilterParameter.endDateParam();
        assertQueryParam(end, "endDate", "Filter by end date (ISO 8601 format)");
        assertThat(schema(end).getFormat()).isEqualTo("date");
        assertThat(schema(end).getExample()).isEqualTo("2026-01-31");
    }

    @Test
    void dateRangeParamsOrderStartThenEnd() {
        assertThat(FilterParameter.dateRangeParams())
                .extracting(Parameter::getName)
                .containsExactly("startDate", "endDate");
    }

    @Test
    void customParamPassesThroughVerbatimIncludingNulls() {
        Parameter param = FilterParameter.customParam("trace", "Trace filter", "abc");
        assertQueryParam(param, "trace", "Trace filter");
        assertThat(schema(param).getExample()).isEqualTo("abc");

        Parameter nulls = FilterParameter.customParam(null, null, null);
        assertThat(nulls.getName()).isNull();
        assertThat(nulls.getDescription()).isNull();
        assertThat(schema(nulls).getExample()).isNull();
    }

    @Test
    void addToAppendsAndReturnsSameOperation() {
        Operation operation = new Operation();
        operation.addParametersItem(FilterParameter.customParam("seed", "seeded", "1"));

        Operation result = FilterParameter.addTo(operation,
                List.of(FilterParameter.searchParam("q"), FilterParameter.statusParam("A")));

        assertThat(result).isSameAs(operation);
        assertThat(operation.getParameters())
                .extracting(Parameter::getName)
                .containsExactly("seed", "search", "status");
    }

    @Test
    void addToEmptyListLeavesParametersNull() {
        Operation operation = new Operation();

        FilterParameter.addTo(operation, List.of());

        assertThat(operation.getParameters()).isNull();
    }
}
