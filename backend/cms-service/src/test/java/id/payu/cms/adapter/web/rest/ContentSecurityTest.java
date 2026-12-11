package id.payu.cms.adapter.web.rest;

import id.payu.cms.interfaces.dto.ContentResponse;
import id.payu.cms.application.service.ContentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QAMVP-014 (cms): unauthenticated → 401; authenticated without
 * admin/cms_editor/cms_admin authority → 403 (RBAC); with authority → 201.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@org.testcontainers.junit.jupiter.Testcontainers(disabledWithoutDocker = true)
@org.springframework.test.context.ActiveProfiles("container")
@AutoConfigureMockMvc
@Import(id.payu.cms.config.TestSecurityConfig.class)
@DisplayName("QAMVP-014 — cms security: 401/403 RBAC")
class ContentSecurityTest {

    // Loop 42 (CMS-SECURITY-TEST-001): harness aligned with
    // ContentRepositoryIntegrationTest — Testcontainers PG instead of the
    // hardcoded localhost:5432 that failed context startup everywhere.
    // @Testcontainers is load-bearing (auto-start before context load +
    // dockerless skip); the manual start/stop mirrors the repo IT verbatim
    // (GenericContainer.start() early-returns when already running).
    @org.testcontainers.junit.jupiter.Container
    static org.testcontainers.containers.PostgreSQLContainer<?> postgres = new org.testcontainers.containers.PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("cms_test")
            .withUsername("test")
            .withPassword("test");

    @org.junit.jupiter.api.BeforeAll
    static void startContainer() {
        postgres.start();
    }

    @org.junit.jupiter.api.AfterAll
    static void stopContainer() {
        if (postgres != null && postgres.isRunning()) {
            postgres.stop();
        }
    }

    @org.springframework.test.context.DynamicPropertySource
    static void configureProperties(org.springframework.test.context.DynamicPropertyRegistry registry) {
        // Override both spring.datasource.url AND spring.flyway.url to bypass
        // hardcoded application.yml url + ensure Flyway picks up the container URL.
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.url", postgres::getJdbcUrl);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
        // Profile "container" counts as prod for SecurityAutoConfiguration
        // GAP-30 validation — pin test-only encryption material (loop 33).
        registry.add("payu.security.encryption.salt", () -> "test-salt-for-it-only");
        registry.add("payu.security.encryption.password", () -> "test-password-for-it-only");
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ContentService contentService;

    private static final String BODY = "{\"contentType\":\"BANNER\",\"title\":\"Launch promo\"}";

    @Test
    @DisplayName("unauthenticated request is rejected with 401")
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/contents"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("authenticated user without admin/cms authority is rejected with 403")
    void missingAuthorityIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/contents")
                        .with(jwt().jwt(j -> j.claim("scope", "read")))
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("authenticated cms_editor creates content with 201")
    void cmsEditorCreatesContent() throws Exception {
        ContentResponse response = mock(ContentResponse.class);
        when(contentService.createContent(any(), anyString())).thenReturn(response);

        mockMvc.perform(post("/api/v1/contents")
                        .with(jwt().authorities(() -> "ROLE_CMS_EDITOR"))
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isCreated());
    }
}
