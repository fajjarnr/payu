package id.payu.productcatalog.adapter.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.productcatalog.domain.model.ProductType;
import id.payu.productcatalog.interfaces.dto.CreateProductRequest;
import id.payu.productcatalog.interfaces.dto.UpdateProductRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for Product Catalog REST endpoints.
 * Uses Testcontainers for PostgreSQL database.
 *
 * Loop 33: prod starter security chain stays live (no test profile), so
 * /products/** is permitAll and /admin/** requires ROLE_ADMIN via the
 * mocked JwtDecoder. Response bodies are RAW (BaseController does not wrap
 * in ApiResponse) — jsonPath expectations follow that contract.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
class ProductControllerIntegrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("product_catalog_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {
        // Default delegate: any Bearer token resolves to the ADMIN principal
        // (realm_access roles ["ADMIN"] -> ROLE_ADMIN via the starter converter).
        // Public GET tests send no header and exercise permitAll instead.
        when(jwtDecoder.decode(anyString())).thenReturn(jwtWithRoles("ADMIN"));
    }

    private static Jwt jwtWithRoles(String... roles) {
        return new Jwt("test-token", Instant.now(), Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", "test-user",
                        "iss", "https://fake-issuer.example.com",
                        "realm_access", Map.of("roles", List.of(roles))));
    }

    private static String adminBearer() {
        return "Bearer admin-token";
    }

    @Test
    void shouldGetAllActiveProducts() throws Exception {
        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[*].productCode", org.hamcrest.Matchers.hasItem("SAVINGS_BASIC")))
                .andExpect(jsonPath("$[*].active", org.hamcrest.Matchers.hasItem(true)));
    }

    @Test
    void shouldGetProductByCode() throws Exception {
        // Assuming SAVINGS_BASIC is seeded
        mockMvc.perform(get("/products/SAVINGS_BASIC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productCode").value("SAVINGS_BASIC"))
                .andExpect(jsonPath("$.productType").value("SAVINGS"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void shouldReturnNotFoundForUnknownProduct() throws Exception {
        mockMvc.perform(get("/products/UNKNOWN_PRODUCT"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldGetProductParameter() throws Exception {
        mockMvc.perform(get("/products/SAVINGS_BASIC/parameters/minimumBalance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").exists());
    }

    @Test
    void shouldGetProductsByType() throws Exception {
        // Real endpoint is GET /admin/products/type/{type} (admin-only);
        // the former ?type= query param on the public list is ignored by prod.
        mockMvc.perform(get("/admin/products/type/SAVINGS")
                        .header("Authorization", adminBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[*].productType", org.hamcrest.Matchers.hasItem("SAVINGS")));
    }

    @Test
    void shouldCreateProductAsAdmin() throws Exception {
        Map<String, Object> params = new HashMap<>();
        params.put("testParam", "testValue");

        CreateProductRequest request = CreateProductRequest.builder()
                .productCode("TEST_PRODUCT_001")
                .productType(ProductType.LOAN)
                .name("Test Loan Product")
                .description("A test loan product")
                .parameters(params)
                .build();

        mockMvc.perform(post("/admin/products")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productCode").value("TEST_PRODUCT_001"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void shouldReturnConflictForDuplicateProduct() throws Exception {
        // PRODUCT-DUPLICATE-409-001: duplicate product code is a 409 conflict
        // with stable problem code PRODUCT_ALREADY_EXISTS.
        CreateProductRequest request = CreateProductRequest.builder()
                .productCode("DUPLICATE_TEST")
                .productType(ProductType.SAVINGS)
                .name("Duplicate Test")
                .build();

        mockMvc.perform(post("/admin/products")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/admin/products")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_ALREADY_EXISTS"));
    }

    @Test
    void shouldUpdateProductAsAdmin() throws Exception {
        CreateProductRequest createRequest = CreateProductRequest.builder()
                .productCode("UPDATE_TEST")
                .productType(ProductType.LOAN)
                .name("Original Name")
                .build();

        mockMvc.perform(post("/admin/products")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated());

        UpdateProductRequest updateRequest = UpdateProductRequest.builder()
                .productType(ProductType.LOAN)
                .name("Updated Name")
                .description("Updated Description")
                .build();

        mockMvc.perform(put("/admin/products/UPDATE_TEST")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Name"))
                .andExpect(jsonPath("$.description").value("Updated Description"));
    }

    @Test
    void shouldDeactivateAndActivateProduct() throws Exception {
        CreateProductRequest request = CreateProductRequest.builder()
                .productCode("TOGGLE_TEST")
                .productType(ProductType.SAVINGS)
                .name("Toggle Test")
                .build();

        mockMvc.perform(post("/admin/products")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        // Prod contract: DELETE /{code} -> 204 (deactivate), POST /{code}/activate -> 204.
        mockMvc.perform(delete("/admin/products/TOGGLE_TEST")
                        .header("Authorization", adminBearer()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/products/TOGGLE_TEST"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/admin/products/TOGGLE_TEST/activate")
                        .header("Authorization", adminBearer()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/products/TOGGLE_TEST"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void shouldReturnBadRequestForInvalidProductType() throws Exception {
        // Use raw JSON to send an invalid product type string that can't deserialize to ProductType enum
        String invalidJson = "{\"productCode\":\"INVALID_TYPE\",\"productType\":\"INVALID\",\"name\":\"Invalid Type Test\"}";

        mockMvc.perform(post("/admin/products")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReturnBadRequestForMissingRequiredFields() throws Exception {
        CreateProductRequest request = CreateProductRequest.builder()
                .productCode("MISSING_FIELDS")
                // Missing productType and name — left null
                .build();

        mockMvc.perform(post("/admin/products")
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldListSeededProductOnAdminEndpoint() throws Exception {
        // Prod has no ?search= support; admin list contains the seeded product.
        mockMvc.perform(get("/admin/products")
                        .header("Authorization", adminBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[*].productCode", org.hamcrest.Matchers.hasItem("SAVINGS_BASIC")));
    }

    @Test
    void shouldReturnAllActiveProductsUnpaginated() throws Exception {
        // Prod has no pagination support; public list returns the full active array.
        mockMvc.perform(get("/products")
                        .param("page", "0")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[*].productCode", org.hamcrest.Matchers.hasItem("SAVINGS_BASIC")));
    }

    @Test
    void shouldRejectUnauthenticatedAndNonAdminAdminAccess() throws Exception {
        // Negative sentinel (loop 33 C2): the harness fix must not become permit-all.
        mockMvc.perform(post("/admin/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productCode\":\"NOPE\",\"productType\":\"SAVINGS\",\"name\":\"Nope\"}"))
                .andExpect(status().isUnauthorized());

        when(jwtDecoder.decode("user-token")).thenReturn(jwtWithRoles("user"));
        mockMvc.perform(post("/admin/products")
                        .header("Authorization", "Bearer user-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productCode\":\"NOPE2\",\"productType\":\"SAVINGS\",\"name\":\"Nope\"}"))
                .andExpect(status().isForbidden());
    }
}
