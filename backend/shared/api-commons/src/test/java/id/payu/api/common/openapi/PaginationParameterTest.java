package id.payu.api.common.openapi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link PaginationParameter} factories (loop 76).
 * Note the swagger-core 2.2.19 trap: IntegerSchema.cast() converts the
 * BigDecimal defaults set in production code to runtime Integer values,
 * so getDefault() is asserted against int literals, never BigDecimal.
 * getIn() returns the String "query", not an enum.
 */
class PaginationParameterTest {

    @Test
    void pageParamShape() {
        Parameter param = PaginationParameter.pageParam();

        assertThat(param.getName()).isEqualTo("page");
        assertThat(param.getIn()).isEqualTo("query");
        assertThat(param.getDescription()).isEqualTo("Page number (0-based)");
        assertThat(param.getRequired()).isFalse();
        assertThat(param.getSchema()).isInstanceOf(IntegerSchema.class);
        IntegerSchema schema = (IntegerSchema) param.getSchema();
        assertThat(schema.getDefault()).isEqualTo(0);
        assertThat(schema.getMinimum()).isEqualByComparingTo("0");
        assertThat(schema.getExample()).isEqualTo(0);
    }

    @Test
    void sizeParamShape() {
        Parameter param = PaginationParameter.sizeParam();

        assertThat(param.getName()).isEqualTo("size");
        assertThat(param.getIn()).isEqualTo("query");
        assertThat(param.getDescription()).isEqualTo("Number of items per page");
        assertThat(param.getRequired()).isFalse();
        assertThat(param.getSchema()).isInstanceOf(IntegerSchema.class);
        IntegerSchema schema = (IntegerSchema) param.getSchema();
        assertThat(schema.getDefault()).isEqualTo(20);
        assertThat(schema.getMinimum()).isEqualByComparingTo("1");
        assertThat(schema.getMaximum()).isEqualByComparingTo("100");
        assertThat(schema.getExample()).isEqualTo(20);
    }

    @Test
    void sortParamShape() {
        Parameter param = PaginationParameter.sortParam();

        assertThat(param.getName()).isEqualTo("sort");
        assertThat(param.getIn()).isEqualTo("query");
        assertThat(param.getDescription()).isEqualTo("Sort field and direction (e.g., createdAt,desc)");
        assertThat(param.getRequired()).isFalse();
        assertThat(param.getSchema()).isInstanceOf(StringSchema.class);
        StringSchema schema = (StringSchema) param.getSchema();
        assertThat(schema.getDefault()).isEqualTo("createdAt,desc");
        assertThat(schema.getExample()).isEqualTo("amount,asc");
    }

    @Test
    void allReturnsPageSizeSortInOrder() {
        List<Parameter> all = PaginationParameter.all();

        assertThat(all).extracting(Parameter::getName)
                .containsExactly("page", "size", "sort");
    }

    @Test
    void addToAppendsAllParametersAndReturnsSameOperation() {
        Operation operation = new Operation();

        Operation result = PaginationParameter.addTo(operation);

        assertThat(result).isSameAs(operation);
        assertThat(operation.getParameters()).extracting(Parameter::getName)
                .containsExactly("page", "size", "sort");
    }
}
