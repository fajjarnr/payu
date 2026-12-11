package id.payu.productcatalog.adapter.web.admin;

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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.productcatalog.domain.model.ProductDefinition;
import id.payu.productcatalog.domain.model.ProductType;
import id.payu.productcatalog.domain.port.in.ProductCatalogUseCase;
import id.payu.productcatalog.interfaces.dto.CreateProductRequest;
import id.payu.productcatalog.interfaces.dto.ProductResponse;
import id.payu.productcatalog.interfaces.dto.UpdateProductRequest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of AdminProductController
 * (product-catalog-service).
 *
 * <p>Delta over ProductControllerIntegrationTest (MockMvc/Testcontainers:
 * create 201, update, deactivate/activate 204, by-type, admin list over
 * HTTP): this class claims ONLY the uncovered plain surface — builder
 * captors field-by-field (ProductDefinition has no equals), Location built
 * from the RETURNED product's code, eight-field toResponse mapping on
 * distinct sentinels, admin getProduct present/absent RAW 404 (integration
 * 404 targets the public route), and empty-list okList identity. Happy-path
 * HTTP behaviour, validation and security negatives are not re-pinned.
 * Product BaseController returns RAW bodies (no envelope); okList maps
 * null/empty to a fresh List.of(). BYPASSED: class @PreAuthorize("ADMIN"),
 * @Audited, @Valid, path binding.
 */
class AdminProductControllerTest {

    private AdminProductController controller;
    private ProductCatalogUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(ProductCatalogUseCase.class);
        controller = new AdminProductController(useCase);
    }

    private ProductDefinition returnedFixture() {
        return new ProductDefinition("RETURNED-CODE", ProductType.SAVINGS, "Returned Name",
                "returned desc", true, Map.of("rk", "rv"),
                LocalDateTime.of(2026, 3, 1, 8, 0), LocalDateTime.of(2026, 3, 2, 9, 30), 7L);
    }

    private void assertMapping(ProductResponse r) {
        assertEquals("RETURNED-CODE", r.getProductCode());
        assertEquals(ProductType.SAVINGS, r.getProductType());
        assertEquals("Returned Name", r.getName());
        assertEquals("returned desc", r.getDescription());
        assertTrue(r.isActive());
        assertEquals(Map.of("rk", "rv"), r.getParameters());
        assertEquals(LocalDateTime.of(2026, 3, 1, 8, 0), r.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 3, 2, 9, 30), r.getUpdatedAt());
    }

    @Test
    void create201LocationFromReturnedCodeCaptorFieldsMapping() {
        Map<String, Object> params = Map.of("limit", 500);
        CreateProductRequest request = new CreateProductRequest();
        request.setProductCode("REQ-CODE");
        request.setProductType(ProductType.LOAN);
        request.setName("Req Name");
        request.setDescription("req desc");
        request.setParameters(params);
        when(useCase.createProduct(any())).thenReturn(returnedFixture());

        ResponseEntity<ProductResponse> r = controller.createProduct(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/admin/products/RETURNED-CODE", r.getHeaders().getLocation().getPath());
        assertMapping(r.getBody());

        ArgumentCaptor<ProductDefinition> captor = ArgumentCaptor.forClass(ProductDefinition.class);
        verify(useCase).createProduct(captor.capture());
        ProductDefinition built = captor.getValue();
        assertEquals("REQ-CODE", built.getProductCode());
        assertEquals(ProductType.LOAN, built.getProductType());
        assertEquals("Req Name", built.getName());
        assertEquals("req desc", built.getDescription());
        assertSame(params, built.getParameters());
        assertFalse(built.isActive());
        assertNull(built.getVersion());
        assertNull(built.getCreatedAt());
        assertNull(built.getUpdatedAt());
    }

    @Test
    void getAllOkListMappingTwoElements() {
        ProductDefinition second = new ProductDefinition("SECOND-CODE", ProductType.DEPOSIT, "Second",
                "second desc", false, Map.of(),
                LocalDateTime.of(2026, 4, 1, 8, 0), LocalDateTime.of(2026, 4, 2, 8, 0), 3L);
        when(useCase.getAllProducts()).thenReturn(List.of(returnedFixture(), second));

        ResponseEntity<List<ProductResponse>> r = controller.getAllProducts();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().size());
        assertMapping(r.getBody().get(0));
        assertEquals("SECOND-CODE", r.getBody().get(1).getProductCode());
        assertFalse(r.getBody().get(1).isActive());
        verify(useCase).getAllProducts();
    }

    @Test
    void getAllEmptyOkListFreshEmptyBody() {
        when(useCase.getAllProducts()).thenReturn(List.of());

        ResponseEntity<List<ProductResponse>> r = controller.getAllProducts();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(List.of(), r.getBody());
        assertTrue(r.getBody().isEmpty());
    }

    @Test
    void getProductPresentOkMapping() {
        when(useCase.getProduct("RETURNED-CODE")).thenReturn(Optional.of(returnedFixture()));

        ResponseEntity<ProductResponse> r = controller.getProduct("RETURNED-CODE");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());
        verify(useCase).getProduct("RETURNED-CODE");
    }

    @Test
    void getProductAbsentRaw404NullBody() {
        when(useCase.getProduct("missing")).thenReturn(Optional.empty());

        ResponseEntity<ProductResponse> r = controller.getProduct("missing");

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertNull(r.getBody());
    }

    @Test
    void updateCaptorProductCodeNullMapping() {
        Map<String, Object> params = Map.of("rate", 12);
        UpdateProductRequest request = new UpdateProductRequest();
        request.setProductType(ProductType.PAYLATER);
        request.setName("Updated Name");
        request.setDescription("updated desc");
        request.setParameters(params);
        when(useCase.updateProduct(eq("CODE-1"), any())).thenReturn(returnedFixture());

        ResponseEntity<ProductResponse> r = controller.updateProduct("CODE-1", request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());

        ArgumentCaptor<ProductDefinition> captor = ArgumentCaptor.forClass(ProductDefinition.class);
        verify(useCase).updateProduct(eq("CODE-1"), captor.capture());
        ProductDefinition built = captor.getValue();
        assertNull(built.getProductCode());
        assertEquals(ProductType.PAYLATER, built.getProductType());
        assertEquals("Updated Name", built.getName());
        assertEquals("updated desc", built.getDescription());
        assertSame(params, built.getParameters());
        assertFalse(built.isActive());
        assertNull(built.getVersion());
        assertNull(built.getCreatedAt());
        assertNull(built.getUpdatedAt());
    }

    @Test
    void deactivate204Captor() {
        ResponseEntity<Void> r = controller.deactivateProduct("CODE-1");

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(useCase).deactivateProduct("CODE-1");
    }

    @Test
    void activate204Captor() {
        ResponseEntity<Void> r = controller.activateProduct("CODE-1");

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(useCase).activateProduct("CODE-1");
    }

    @Test
    void getByTypeCaptorMapping() {
        when(useCase.getProductsByType(ProductType.LOAN)).thenReturn(List.of(returnedFixture()));

        ResponseEntity<List<ProductResponse>> r = controller.getProductsByType(ProductType.LOAN);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(1, r.getBody().size());
        assertMapping(r.getBody().get(0));
        verify(useCase).getProductsByType(ProductType.LOAN);
    }

    @Test
    void useCaseExceptionPropagatesSameInstanceCreate() {
        RuntimeException boom = new RuntimeException("duplicate code");
        doThrow(boom).when(useCase).createProduct(any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.createProduct(new CreateProductRequest()));
        assertSame(boom, thrown);
    }
}
