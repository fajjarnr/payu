package id.payu.security.multitenancy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link TenantFilter} (loop 71) via the public
 * {@code doFilter} (the container contract incl. OncePerRequestFilter
 * already-filtered handling), fresh mock request per test. During-chain
 * state is captured inside the chain lambda — after return only the
 * cleared state is observable. Hermetic TenantContext discipline both
 * directions (loop 70). Registration/back-off already pinned by
 * TenantConfigurationTest — not duplicated here.
 */
@DisplayName("TenantFilter")
class TenantFilterTest {

    private TenantFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private final AtomicReference<String> tenantDuringChain = new AtomicReference<>();
    private final AtomicReference<Boolean> isSetDuringChain = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        filter = new TenantFilter();
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private FilterChain capturingChain() {
        return (req, res) -> {
            tenantDuringChain.set(TenantContext.getTenantId());
            isSetDuringChain.set(TenantContext.isSet());
        };
    }

    @Nested
    @DisplayName("header selection")
    class HeaderSelectionTests {

        @Test
        @DisplayName("X-Tenant-Id wins over X-Partner-Id")
        void tenantHeaderWins() throws Exception {
            request.addHeader(TenantFilter.TENANT_HEADER, "tenant-a");
            request.addHeader(TenantFilter.PARTNER_HEADER, "partner-b");

            filter.doFilter(request, response, capturingChain());

            assertThat(tenantDuringChain.get()).isEqualTo("tenant-a");
            assertThat(isSetDuringChain.get()).isTrue();
        }

        @Test
        @DisplayName("blank X-Tenant-Id falls back to X-Partner-Id")
        void blankTenantFallsBackToPartner() throws Exception {
            request.addHeader(TenantFilter.TENANT_HEADER, "   ");
            request.addHeader(TenantFilter.PARTNER_HEADER, "partner-b");

            filter.doFilter(request, response, capturingChain());

            assertThat(tenantDuringChain.get()).isEqualTo("partner-b");
            assertThat(isSetDuringChain.get()).isTrue();
        }

        @Test
        @DisplayName("absent X-Tenant-Id falls back to X-Partner-Id")
        void absentTenantFallsBackToPartner() throws Exception {
            request.addHeader(TenantFilter.PARTNER_HEADER, "partner-b");

            filter.doFilter(request, response, capturingChain());

            assertThat(tenantDuringChain.get()).isEqualTo("partner-b");
        }

        @Test
        @DisplayName("tenant header value is trimmed by TenantContext")
        void tenantHeaderTrimmed() throws Exception {
            request.addHeader(TenantFilter.TENANT_HEADER, "  tenant-a  ");

            filter.doFilter(request, response, capturingChain());

            assertThat(tenantDuringChain.get()).isEqualTo("tenant-a");
        }

        @Test
        @DisplayName("no headers resolves to default tenant, not set, during chain")
        void noHeadersDefaultsDuringChain() throws Exception {
            filter.doFilter(request, response, capturingChain());

            assertThat(tenantDuringChain.get()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(isSetDuringChain.get()).isFalse();
        }
    }

    @Nested
    @DisplayName("lifecycle")
    class LifecycleTests {

        @Test
        @DisplayName("context is cleared after normal completion")
        void clearedAfterCompletion() throws Exception {
            request.addHeader(TenantFilter.TENANT_HEADER, "tenant-a");

            filter.doFilter(request, response, capturingChain());

            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
        }

        @Test
        @DisplayName("chain exception propagates same instance and context is still cleared")
        void chainExceptionPropagatesAndClears() {
            request.addHeader(TenantFilter.TENANT_HEADER, "tenant-a");
            ServletException boom = new ServletException("downstream boom");
            FilterChain throwing = (req, res) -> {
                throw boom;
            };

            assertThatThrownBy(() -> filter.doFilter(request, response, throwing))
                    .isSameAs(boom);
            assertThat(TenantContext.isSet()).isFalse();
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
        }

        @Test
        @DisplayName("IOException from chain also propagates with context cleared")
        void ioExceptionPropagatesAndClears() {
            request.addHeader(TenantFilter.TENANT_HEADER, "tenant-a");
            FilterChain throwing = (req, res) -> {
                throw new IOException("io boom");
            };

            assertThatThrownBy(() -> filter.doFilter(request, response, throwing))
                    .isInstanceOf(IOException.class);
            assertThat(TenantContext.isSet()).isFalse();
        }
    }
}
