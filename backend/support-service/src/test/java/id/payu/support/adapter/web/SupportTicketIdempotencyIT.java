package id.payu.support.adapter.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import id.payu.support.application.service.SupportTicketService;
import id.payu.support.config.SupportIdempotencyTestConfig;
import id.payu.support.config.TestSecurityConfig;
import id.payu.support.interfaces.dto.SupportTicketResponse;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * SUPPORT-TICKET-IDEMPOTENCY-001 enforcement IT (loop 157): createTicket is
 * guarded by the api-commons {@code @Idempotent(required=true)} interceptor —
 * missing/non-UUID key 400, duplicate submission replays the cached 201
 * without re-running the controller (service runs exactly once), same key
 * with a different payload 409. Harness mirrors SupportResourceTest plus the
 * in-memory idempotency test config (adapted from dispute loop 39).
 * Loop 174: TicketCreated publish moved inside SupportTicketService.create's
 * transaction (controller no longer publishes; atomicity pinned separately
 * in SupportTicketAtomicityIT) — replay pin is the service invocation count.
 */
@SpringBootTest
@Import({TestSecurityConfig.class, SupportIdempotencyTestConfig.class})
@ActiveProfiles("test")
class SupportTicketIdempotencyIT {

    private static final String BODY = "{\"subject\":\"Cannot login\",\"description\":\"locked out\"}";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @MockitoBean
    private SupportTicketService ticketService;

    // Loop 158: the starter's real response-caching filter registration
    // (package-private filter class — reached via its registration bean,
    // billing precedent), added to the MockMvc chain like the request
    // filter mirror in SupportIdempotencyTestConfig.
    @Autowired
    private FilterRegistrationBean<?> idempotencyResponseBodyFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .addFilters(new SupportIdempotencyTestConfig.ReplayableBodyFilter(),
                        idempotencyResponseBodyFilter.getFilter())
                .build();
    }

    private SupportTicketResponse ticket(UUID id) {
        Instant now = Instant.parse("2026-12-11T10:00:00Z");
        return new SupportTicketResponse(id, "tenant-1", "anonymous", "Cannot login", "locked out",
                "BILLING", "HIGH", "OPEN", null, now, now, null);
    }

    @Test
    void missingKeyRejected400() throws Exception {
        mockMvc.perform(post("/api/v1/support/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicateSubmissionReplaysWithoutSecondCreate() throws Exception {
        UUID id = UUID.randomUUID();
        when(ticketService.create(any(), any())).thenReturn(ticket(id));
        String key = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("X-Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/support/tickets/" + id))
                .andExpect(jsonPath("$.data.id").value(id.toString()));

        // Replay (loop 158 body + loop 164 headers): cached status, body AND
        // Location — the response-caching filter captures the payload and
        // the interceptor captures allowlisted headers; the retrying client
        // recovers the created ticket exactly as the first caller saw it.
        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("X-Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/support/tickets/" + id))
                .andExpect(jsonPath("$.data.id").value(id.toString()));

        verify(ticketService, times(1)).create(any(), any());
    }

    @Test
    void sameKeyDifferentPayloadConflict409() throws Exception {
        UUID id = UUID.randomUUID();
        when(ticketService.create(any(), any())).thenReturn(ticket(id));
        String key = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("X-Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("X-Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Other\",\"description\":\"different\"}"))
                .andExpect(status().isConflict());

        verify(ticketService, times(1)).create(any(), any());
    }
    @Test
    void failedExecutionEvictsMarkerSoSameKeyCanRetry() throws Exception {
        // Loop 175: a failed first attempt must not poison the key — the
        // retry with the same key+payload re-executes instead of replaying
        // a fabricated 500 or 409ing on a leaked in-progress marker.
        UUID id = UUID.randomUUID();
        String key = UUID.randomUUID().toString();
        when(ticketService.create(any(), any()))
                .thenThrow(new RuntimeException("transient downstream failure"))
                .thenReturn(ticket(id));

        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("X-Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isInternalServerError());

        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("X-Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(id.toString()));

        verify(ticketService, times(2)).create(any(), any());
    }

}
