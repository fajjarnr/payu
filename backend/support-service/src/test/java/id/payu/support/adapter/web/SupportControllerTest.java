package id.payu.support.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
 import id.payu.api.common.response.ApiResponse;
 import org.mockito.InOrder;

import id.payu.commons.idempotency.Idempotent;
import id.payu.support.application.service.AgentService;
import id.payu.support.application.service.AgentTrainingService;
import id.payu.support.application.service.FaqService;
import id.payu.support.application.service.SupportTicketService;
import id.payu.support.application.service.TrainingModuleService;
 import id.payu.support.domain.AgentLevel;
 import id.payu.support.domain.CompletionStatus;
 import id.payu.support.domain.TrainingCategory;
 import id.payu.support.domain.TrainingStatus;
import id.payu.support.interfaces.dto.AgentResponse;
import id.payu.support.interfaces.dto.AgentTrainingResponse;
import id.payu.support.interfaces.dto.AssignTrainingRequest;
import id.payu.support.interfaces.dto.CreateAgentRequest;
import id.payu.support.interfaces.dto.CreateTrainingModuleRequest;
import id.payu.support.interfaces.dto.FaqResponse;
import id.payu.support.interfaces.dto.SupportTicketResponse;
import id.payu.support.interfaces.dto.TrainingModuleResponse;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Characterization of SupportController (/api/v1/support).
 *
 * <p>Plain instantiation bypasses @PreAuthorize, @Valid, and parameter
 * binding — no authorization/validation coverage is claimed. Envelope
 * helpers come from the support BaseController (verbatim code+message
 * notFound, unlike partner-service's formatted overload).
 *
 * <p>Pinned quirks (gate loop 104):
 * <ul>
 *   <li>SUPPORT-TICKET-IDEMPOTENCY-001 FIXED (loop 157): createTicket carries
 *       @Idempotent(required=true) — dedup is enforced by the
 *       IdempotencyInterceptor (this plain-instantiation harness bypasses it,
 *       so enforcement is pinned reflectively + by the starter ITs).</li>
 *   <li>updateAgentStatus missing "active" key unboxes null -> NPE before
 *       the service call (service takes primitive boolean).</li>
 *   <li>trainingPercentage is unclamped: trained > active yields > 100%.</li>
 *   <li>Null @RequestBody maps are container artifacts — excluded from pins
 *       (see gate loop 104); missing KEYS inside a present map are pinned.</li>
 * </ul>
 */
class SupportControllerTest {

    private SupportController controller;
    private AgentService agentService;
    private TrainingModuleService moduleService;
    private AgentTrainingService trainingService;
    private SupportTicketService ticketService;
    private FaqService faqService;
    private id.payu.support.adapter.messaging.SupportOutboxEventAdapter outbox;

    @BeforeEach
    void setUp() {
        agentService = mock(AgentService.class);
        moduleService = mock(TrainingModuleService.class);
        trainingService = mock(AgentTrainingService.class);
        ticketService = mock(SupportTicketService.class);
        faqService = mock(FaqService.class);
        outbox = mock(id.payu.support.adapter.messaging.SupportOutboxEventAdapter.class);
        controller = new SupportController(agentService, moduleService, trainingService,
                ticketService, faqService, outbox);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private AgentResponse agent(long id) {
        return new AgentResponse(id, "EMP-" + id, "Agent " + id, "a" + id + "@x.id", "Support",
                AgentLevel.SENIOR, true, LocalDateTime.of(2026, 1, 1, 9, 0), LocalDateTime.of(2026, 1, 2, 9, 0));
    }

    private TrainingModuleResponse module(long id) {
        return new TrainingModuleResponse(id, "MOD-" + id, "Title " + id, "Desc",
                TrainingCategory.COMPLIANCE, 60, TrainingStatus.ACTIVE, true,
                LocalDateTime.of(2026, 1, 1, 9, 0), LocalDateTime.of(2026, 1, 2, 9, 0));
    }

    private AgentTrainingResponse training(long id, long agentId, long moduleId) {
        return new AgentTrainingResponse(id, agentId, "Agent " + agentId, moduleId, "Mod " + moduleId,
                CompletionStatus.IN_PROGRESS, 80, LocalDateTime.of(2026, 1, 1, 9, 0), null, "notes",
                LocalDateTime.of(2026, 1, 1, 9, 0), LocalDateTime.of(2026, 1, 2, 9, 0));
    }

    private SupportTicketResponse ticket(UUID id, String userId) {
        Instant now = Instant.parse("2026-12-11T10:00:00Z");
        return new SupportTicketResponse(id, "tenant-1", userId, "Help", "Desc", "BILLING",
                "HIGH", "OPEN", null, now, now, null);
    }

    private void authenticateAs(String name) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null, List.of()));
    }

    // ---------- status / training status ----------

    @Test
    void supportStatusLiteralMap() {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getSupportStatus();
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("service", "support-service", "status", "UP", "version", "1.0.0"),
                r.getBody().getData());
    }

    @Test
    void trainingStatusPercentageAndCallOrder() {
        when(agentService.countActiveAgents()).thenReturn(4L);
        when(trainingService.countFullyTrainedAgents()).thenReturn(1L);

        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getTrainingStatus();

        assertEquals(Map.of("activeAgents", 4L, "trainedAgents", 1L, "trainingPercentage", 25.0),
                r.getBody().getData());
 InOrder ord = Mockito.inOrder(agentService, trainingService);
        ord.verify(agentService).countActiveAgents();
        ord.verify(trainingService).countFullyTrainedAgents();
    }

    @Test
    void trainingStatusZeroActiveYieldsZeroPercent() {
        when(agentService.countActiveAgents()).thenReturn(0L);
        when(trainingService.countFullyTrainedAgents()).thenReturn(0L);

        assertEquals(Map.of("activeAgents", 0L, "trainedAgents", 0L, "trainingPercentage", 0.0),
                controller.getTrainingStatus().getBody().getData());
    }

    @Test
    void trainingStatusTrainedAboveActiveUnclampedOver100() {
        when(agentService.countActiveAgents()).thenReturn(2L);
        when(trainingService.countFullyTrainedAgents()).thenReturn(3L);

        assertEquals(150.0, controller.getTrainingStatus().getBody().getData().get("trainingPercentage"));
    }

    // ---------- agents ----------

    @Test
    void getAllAgentsDelegatesSameList() {
        List<AgentResponse> agents = List.of(agent(1), agent(2));
        when(agentService.getAllAgents()).thenReturn(agents);

        ResponseEntity<ApiResponse<List<AgentResponse>>> r = controller.getAllAgents();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(agents, r.getBody().getData());
    }

    @Test
    void createAgent201LocationFromResponseIdAndRequestPassthrough() {
        AgentResponse created = agent(42);
        when(agentService.createAgent(any())).thenReturn(created);
        CreateAgentRequest request = new CreateAgentRequest("EMP-42", "New Agent", "n@x.id", "Support", AgentLevel.JUNIOR);

        ResponseEntity<ApiResponse<AgentResponse>> r = controller.createAgent(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/support/agents/42", r.getHeaders().getLocation().toString());
        assertSame(created, r.getBody().getData());
        verify(agentService).createAgent(request);
    }

    @Test
    void getAgentByIdPresent200Absent404Agent404() {
        AgentResponse agent = agent(5);
        when(agentService.getAgentById(5L)).thenReturn(agent);
        ResponseEntity<ApiResponse<AgentResponse>> ok = controller.getAgentById(5L);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertSame(agent, ok.getBody().getData());

        when(agentService.getAgentById(9L)).thenReturn(null);
        ResponseEntity<ApiResponse<AgentResponse>> missing = controller.getAgentById(9L);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        assertFalse(missing.getBody().isSuccess());
        assertNull(missing.getBody().getData());
        assertEquals("AGENT_404", missing.getBody().getError().getCode());
        assertEquals("Agent not found", missing.getBody().getError().getMessage());
    }

    @Test
    void getAgentByEmployeeIdAbsent404SameCode() {
        when(agentService.getAgentByEmployeeId("EMP-X")).thenReturn(null);
 AgentResponse byEmployee = agent(8);
 when(agentService.getAgentByEmployeeId("EMP-8")).thenReturn(byEmployee);
 ResponseEntity<ApiResponse<AgentResponse>> okEmp = controller.getAgentByEmployeeId("EMP-8");
 assertEquals(HttpStatus.OK, okEmp.getStatusCode());
 assertSame(byEmployee, okEmp.getBody().getData());

        ResponseEntity<ApiResponse<AgentResponse>> r = controller.getAgentByEmployeeId("EMP-X");

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("AGENT_404", r.getBody().getError().getCode());
        assertEquals("Agent not found", r.getBody().getError().getMessage());
    }

    @Test
    void updateAgentStatusHappyAndAbsentKeyNpeBeforeService() {
        AgentResponse updated = agent(5);
        when(agentService.updateAgentStatus(5L, true)).thenReturn(updated);

        ResponseEntity<ApiResponse<AgentResponse>> r = controller.updateAgentStatus(5L, Map.of("active", true));
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(updated, r.getBody().getData());

        assertThrows(NullPointerException.class, () -> controller.updateAgentStatus(5L, Map.of()));
        verify(agentService, times(1)).updateAgentStatus(eq(5L), eq(true));
        verify(agentService, never()).updateAgentStatus(eq(5L), eq(false));
    }

    @Test
    void updateAgentStatusNullResult404() {
        when(agentService.updateAgentStatus(9L, false)).thenReturn(null);

        ResponseEntity<ApiResponse<AgentResponse>> r = controller.updateAgentStatus(9L, Map.of("active", false));

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("AGENT_404", r.getBody().getError().getCode());
 assertFalse(r.getBody().isSuccess());
 assertNull(r.getBody().getData());
 assertEquals("Agent not found", r.getBody().getError().getMessage());
    }

    // ---------- modules ----------

    @Test
    void modulesListAndMandatoryDelegate() {
        List<TrainingModuleResponse> all = List.of(module(1));
        when(moduleService.getAllTrainingModules()).thenReturn(all);
        assertSame(all, controller.getAllModules().getBody().getData());

        List<TrainingModuleResponse> mandatory = List.of(module(2));
        when(moduleService.getMandatoryModules()).thenReturn(mandatory);
        assertSame(mandatory, controller.getMandatoryModules().getBody().getData());
    }

    @Test
    void createModule201LocationFromResponseId() {
        TrainingModuleResponse created = module(7);
        when(moduleService.createModule(any())).thenReturn(created);
        CreateTrainingModuleRequest request = new CreateTrainingModuleRequest(
                "MOD-7", "Title", "Desc", TrainingCategory.SYSTEMS, 45, TrainingStatus.DRAFT, false);

        ResponseEntity<ApiResponse<TrainingModuleResponse>> r = controller.createModule(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/support/modules/7", r.getHeaders().getLocation().toString());
        assertSame(created, r.getBody().getData());
        verify(moduleService).createModule(request);
    }

    @Test
    void getModuleByIdAbsent404Module404() {
        when(moduleService.getModuleById(9L)).thenReturn(null);
 TrainingModuleResponse present = module(4);
 when(moduleService.getModuleById(4L)).thenReturn(present);
 ResponseEntity<ApiResponse<TrainingModuleResponse>> okMod = controller.getModuleById(4L);
 assertEquals(HttpStatus.OK, okMod.getStatusCode());
 assertSame(present, okMod.getBody().getData());

        ResponseEntity<ApiResponse<TrainingModuleResponse>> r = controller.getModuleById(9L);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("MODULE_404", r.getBody().getError().getCode());
        assertEquals("Training module not found", r.getBody().getError().getMessage());
    }

    @Test
    void updateModuleStatusHappyEnumPassthrough() {
        TrainingModuleResponse updated = module(3);
        when(moduleService.updateModuleStatus(3L, TrainingStatus.ARCHIVED)).thenReturn(updated);

        ResponseEntity<ApiResponse<TrainingModuleResponse>> r =
                controller.updateModuleStatus(3L, Map.of("status", "ARCHIVED"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(updated, r.getBody().getData());
    }

    @Test
    void updateModuleStatusMissingKeyNpeAndInvalidEnumIaeServiceNever() {
        assertThrows(NullPointerException.class, () -> controller.updateModuleStatus(3L, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> controller.updateModuleStatus(3L, Map.of("status", "active")));
        assertThrows(IllegalArgumentException.class,
                () -> controller.updateModuleStatus(3L, Map.of("status", "BOGUS")));
        verify(moduleService, never()).updateModuleStatus(any(), any());
    }

    @Test
    void updateModuleStatusNullResult404() {
        when(moduleService.updateModuleStatus(9L, TrainingStatus.ACTIVE)).thenReturn(null);

        ResponseEntity<ApiResponse<TrainingModuleResponse>> r =
                controller.updateModuleStatus(9L, Map.of("status", "ACTIVE"));

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("MODULE_404", r.getBody().getError().getCode());
 assertFalse(r.getBody().isSuccess());
 assertNull(r.getBody().getData());
 assertEquals("Training module not found", r.getBody().getError().getMessage());
    }

    // ---------- trainings ----------

    @Test
    void trainingsDelegationsPassIdsVerbatim() {
        List<AgentTrainingResponse> all = List.of(training(1, 5, 6));
        when(trainingService.getAllAgentTrainings()).thenReturn(all);
        assertSame(all, controller.getAllTrainings().getBody().getData());

        when(trainingService.getTrainingsByAgent(5L)).thenReturn(all);
        assertSame(all, controller.getTrainingsByAgent(5L).getBody().getData());

        when(trainingService.getTrainingsByModule(6L)).thenReturn(all);
        assertSame(all, controller.getTrainingsByModule(6L).getBody().getData());
    }

    @Test
    void getAgentTrainingAbsent404Training404() {
        when(trainingService.getAgentTraining(5L, 6L)).thenReturn(null);
 AgentTrainingResponse presentTraining = training(3, 5, 6);
 when(trainingService.getAgentTraining(5L, 7L)).thenReturn(presentTraining);
 ResponseEntity<ApiResponse<AgentTrainingResponse>> okTr = controller.getAgentTraining(5L, 7L);
 assertEquals(HttpStatus.OK, okTr.getStatusCode());
 assertSame(presentTraining, okTr.getBody().getData());

        ResponseEntity<ApiResponse<AgentTrainingResponse>> r = controller.getAgentTraining(5L, 6L);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("TRAINING_404", r.getBody().getError().getCode());
        assertEquals("Training not found", r.getBody().getError().getMessage());
    }

    @Test
    void assignTraining201LocationFromRequestIdsNotResponse() {
        // Response fixture ids deliberately differ from request ids.
        AgentTrainingResponse assigned = training(99, 555, 666);
        when(trainingService.assignTraining(any())).thenReturn(assigned);
        AssignTrainingRequest request = new AssignTrainingRequest(5L, 6L, CompletionStatus.NOT_STARTED, null, null);

        ResponseEntity<ApiResponse<AgentTrainingResponse>> r = controller.assignTraining(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/support/trainings/agent/5/module/6",
                r.getHeaders().getLocation().toString());
        assertSame(assigned, r.getBody().getData());
 verify(trainingService).assignTraining(request);
    }

    @Test
    void checkAgentTrainingStatusMapExactBothValues() {
        when(trainingService.isAgentFullyTrained(5L)).thenReturn(true);
        assertEquals(Map.of("agentId", 5L, "fullyTrained", true),
                controller.checkAgentTrainingStatus(5L).getBody().getData());

        when(trainingService.isAgentFullyTrained(6L)).thenReturn(false);
        assertEquals(Map.of("agentId", 6L, "fullyTrained", false),
                controller.checkAgentTrainingStatus(6L).getBody().getData());
    }

    // ---------- tickets / faqs ----------

    @Test
    void createTicketNamedUserPublishesOutboxWithSubject() {
        authenticateAs("user-77");
        UUID id = UUID.randomUUID();
        when(ticketService.create(eq("user-77"), any())).thenReturn(ticket(id, "user-77"));
        Map<String, String> body = Map.of("subject", "Cannot login", "description", "locked out");

        ResponseEntity<ApiResponse<SupportTicketResponse>> r = controller.createTicket(body);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/support/tickets/" + id, r.getHeaders().getLocation().toString());
        verify(ticketService).create("user-77", body);
        verify(outbox).publishTicketCreated(id, "user-77", "Cannot login");
    }

    @Test
    void createTicketMissingSubjectPublishesEmptySubject() {
        authenticateAs("user-77");
        UUID id = UUID.randomUUID();
        when(ticketService.create(any(), any())).thenReturn(ticket(id, "user-77"));

        controller.createTicket(Map.of("description", "no subject"));

        verify(outbox).publishTicketCreated(id, "user-77", "");
    }

    @Test
    void createTicketRequiresIdempotencyInterceptorContract() throws Exception {
        // Loop 157: dedup moved to the @Idempotent interceptor (missing key ->
        // 400, replay -> cached response, mismatch -> 409). Plain instantiation
        // cannot observe it; pin the annotation contract reflectively (same
        // pattern as dispute RefundControllerSecurityTest).
        var method = SupportController.class.getMethod("createTicket", java.util.Map.class);
        Idempotent ann = method.getAnnotation(Idempotent.class);
        assertTrue(ann != null, "createTicket must carry @Idempotent");
        assertTrue(ann.required(), "idempotency key must be required");
        assertEquals("X-Idempotency-Key", ann.headerName());
    }

    @Test
    void createTicketAnonymousWhenNoAuthentication() {
        SecurityContextHolder.clearContext();
        UUID id = UUID.randomUUID();
        when(ticketService.create(eq("anonymous"), any())).thenReturn(ticket(id, "anonymous"));

        ResponseEntity<ApiResponse<SupportTicketResponse>> r =
                controller.createTicket(Map.of("subject", "s"));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        verify(outbox).publishTicketCreated(id, "anonymous", "s");
    }

    @Test
    void createTicketAnonymousUserNameNormalizedToAnonymous() {
        authenticateAs("anonymousUser");
        UUID id = UUID.randomUUID();
        when(ticketService.create(eq("anonymous"), any())).thenReturn(ticket(id, "anonymous"));

        controller.createTicket(Map.of("subject", "s"));

        verify(ticketService).create(eq("anonymous"), any());
    }

    @Test
    void createTicketNullAuthenticationNameFallsToAnonymous() {
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(null);
        SecurityContextHolder.getContext().setAuthentication(auth);
        UUID id = UUID.randomUUID();
        when(ticketService.create(eq("anonymous"), any())).thenReturn(ticket(id, "anonymous"));

        controller.createTicket(Map.of("subject", "s"));

        verify(ticketService).create(eq("anonymous"), any());
    }

    @Test
    void listTicketsPassesUserAndStatusVerbatimIncludingNull() {
        authenticateAs("user-77");
        List<SupportTicketResponse> tickets = List.of(ticket(UUID.randomUUID(), "user-77"));
        when(ticketService.list("user-77", "OPEN")).thenReturn(tickets);

        assertSame(tickets, controller.listTickets("OPEN").getBody().getData());
        verify(ticketService).list("user-77", "OPEN");

        when(ticketService.list("user-77", null)).thenReturn(List.of());
        assertTrue(controller.listTickets(null).getBody().getData().isEmpty());
        verify(ticketService).list("user-77", null);
    }

    @Test
    void listFaqsPassesCategoryVerbatimIncludingNull() {
        List<FaqResponse> faqs = List.of(new FaqResponse(
                UUID.randomUUID(), "Q?", "A.", "BILLING", Instant.parse("2026-01-01T00:00:00Z")));
        when(faqService.list("BILLING")).thenReturn(faqs);
        assertSame(faqs, controller.listFaqs("BILLING").getBody().getData());

        when(faqService.list(null)).thenReturn(List.of());
        assertTrue(controller.listFaqs(null).getBody().getData().isEmpty());
        verify(faqService).list(null);
    }
}
