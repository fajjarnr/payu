package id.payu.gateway.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.gateway.domain.entity.TransformationRule;
import id.payu.gateway.domain.repository.TransformationRuleRepository;
import io.smallrye.mutiny.Multi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Plain-instantiation characterization of RequestTransformationService
 * (gateway-service). RequestTransformationFilterUnitTest mocks this service;
 * service logic itself was untested. JUnit-only manual mocks per gateway
 * filter skill rules; fields assigned directly (same package), init()
 * simulated faithfully (repository stubbed BEFORE init, null-cache NPE is
 * CDI-unreachable and deliberately not pinned).
 *
 * <p>Per-branch dormancy: the HEADER branch is inert in production —
 * collectHeaderOperations consults rule.matches but never adds operations
 * and never calls rule.apply (pinned via recording condition/action).
 * The MASKING branch is live (ResponseTransformationFilter hardcodes
 * enabled=true and calls maskResponseBody for JSON). The uppercase-mime
 * passthrough is a unit-contract pin only: the production filter pre-gates
 * on media type before delegating. MASKING field behavior itself is covered
 * by BodyMaskingRuleTest; this class pins only service-level wiring/gates.
 * BYPASSED: @ApplicationScoped/CDI, @Scheduled refresh, @PostConstruct
 * lifecycle beyond the explicit init() call.
 */
class RequestTransformationServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private RequestTransformationService newService(Multi<?> rules) {
        TransformationRuleRepository repo = mock(TransformationRuleRepository.class);
        when(repo.findAllActiveOrderedByPriority()).thenReturn((Multi<TransformationRule>) rules);
        return newService(repo);
    }

    private RequestTransformationService newService(TransformationRuleRepository repo) {
        RequestTransformationService service = new RequestTransformationService();
        service.ruleRepository = repo;
        service.objectMapper = objectMapper;
        service.init();
        return service;
    }

    private TransformationRule recordingRule(String id, AtomicInteger conditionCalls,
                                               AtomicInteger actionCalls) {
        TransformationRule rule = new TransformationRule(id, "rule-" + id, "desc", 1);
        rule.addCondition(ctx -> {
            conditionCalls.incrementAndGet();
            return true;
        });
        rule.addAction(ctx -> actionCalls.incrementAndGet());
        return rule;
    }

    // ---------- header stub (inert branch) ----------

    @Test
    void requestHeadersStubConditionFiresActionNeverCopyReturned() throws Exception {
        AtomicInteger cond = new AtomicInteger();
        AtomicInteger act = new AtomicInteger();
        TransformationRule rule = recordingRule("r1", cond, act);
        RequestTransformationService service = newService(Multi.createFrom().items(rule));

        Map<String, List<String>> headers = new HashMap<>();
        List<String> values = new ArrayList<>(List.of("v1"));
        headers.put("X-A", values);

        Map<String, List<String>> result = service.transformRequestHeaders("/api/x", "GET", headers);

        assertEquals(headers, result);
        assertTrue(result != headers, "context copy, not the input map");
        assertSame(values, result.get("X-A"));
        assertEquals(1, cond.get());
        assertEquals(0, act.get());
    }

    @Test
    void responseHeadersTwinSameStubBehavior() {
        AtomicInteger cond = new AtomicInteger();
        AtomicInteger act = new AtomicInteger();
        TransformationRule rule = recordingRule("r1", cond, act);
        RequestTransformationService service = newService(Multi.createFrom().items(rule));

        Map<String, List<String>> result = service.transformResponseHeaders(
                "/api/x", "POST", Map.of("X-B", List.of("v2")));

        assertEquals(Map.of("X-B", List.of("v2")), result);
        assertEquals(1, cond.get());
        assertEquals(0, act.get());
    }

    @Test
    void inactiveRuleConditionNeverEvaluated() {
        AtomicInteger cond = new AtomicInteger();
        TransformationRule rule = recordingRule("r1", cond, new AtomicInteger());
        rule.deactivate();
        RequestTransformationService service = newService(Multi.createFrom().items(rule));

        service.transformRequestHeaders("/api/x", "GET", Map.of());

        assertEquals(0, cond.get());
    }

    @Test
    void headersTopLevelCopyInputMutationInvisible() {
        RequestTransformationService service = newService(Multi.createFrom().items());
        Map<String, List<String>> headers = new HashMap<>(Map.of("X-A", List.of("v1")));

        Map<String, List<String>> result = service.transformRequestHeaders("/api/x", "GET", headers);
        headers.put("X-New", List.of("late"));

        assertTrue(!result.containsKey("X-New"));
    }

    @Test
    void nullHeadersReturnsEmptyMutableMap() {
        RequestTransformationService service = newService(Multi.createFrom().items());

        Map<String, List<String>> result = service.transformRequestHeaders("/api/x", "GET", null);

        assertNotNull(result);
        assertEquals(0, result.size());
        result.put("X-After", List.of("v"));
        assertEquals(1, result.size());
    }

    // ---------- init / refresh ----------

    @Test
    void initFailureLeavesEmptyCacheUsable() {
        RuntimeException boom = new RuntimeException("db down");
        RequestTransformationService service = newService(Multi.createFrom().failure(boom));

        Map<String, List<String>> result = service.transformRequestHeaders(
                "/api/x", "GET", Map.of("X-A", List.of("v1")));

        assertEquals(Map.of("X-A", List.of("v1")), result);
    }

    @Test
    void refreshFailurePropagatesSameInstanceAndRetainsPreviousCache() {
        AtomicInteger cond = new AtomicInteger();
        TransformationRule rule = recordingRule("r1", cond, new AtomicInteger());
        TransformationRuleRepository repo = mock(TransformationRuleRepository.class);
        doReturn(Multi.createFrom().iterable(List.of(rule))).when(repo).findAllActiveOrderedByPriority();
        RequestTransformationService service = newService(repo);

        RuntimeException boom = new RuntimeException("db down");
        doReturn(Multi.createFrom().failure(boom)).when(repo).findAllActiveOrderedByPriority();
        cond.set(0);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> service.refreshRules().await().indefinitely());
        assertSame(boom, thrown);

        service.transformRequestHeaders("/api/x", "GET", Map.of());
        assertEquals(1, cond.get());
    }

    @Test
    void refreshSnapshotSourceListMutationInvisible() {
        AtomicInteger cond1 = new AtomicInteger();
        AtomicInteger cond2 = new AtomicInteger();
        TransformationRule rule1 = recordingRule("r1", cond1, new AtomicInteger());
        TransformationRule rule2 = recordingRule("r2", cond2, new AtomicInteger());
        List<TransformationRule> source = new ArrayList<>(List.of(rule1));
        RequestTransformationService service = newService(Multi.createFrom().iterable(source));

        source.add(rule2);
        service.transformRequestHeaders("/api/x", "GET", Map.of());

        assertEquals(1, cond1.get());
        assertEquals(0, cond2.get());
    }

    // ---------- maskResponseBody gates ----------

    @Test
    void maskNullAndBlankBodyPassthroughSameInstance() {
        RequestTransformationService service = newService(Multi.createFrom().items());

        assertNull(service.maskResponseBody("/api/x", "GET", null, "application/json"));
        String blank = "  ";
        assertSame(blank, service.maskResponseBody("/api/x", "GET", blank, "application/json"));
    }

    @Test
    void maskNonJsonAndNullMimePassthroughSameInstance() {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"password\":\"secret123\"}";

        assertSame(body, service.maskResponseBody("/api/x", "GET", body, "text/plain"));
        assertSame(body, service.maskResponseBody("/api/x", "GET", body, null));
    }

    @Test
    void maskUppercaseJsonMimeMasksCaseInsensitive() throws Exception {
        // RESPONSE-TRANSFORM-MEDIATYPE-SUBSTRING-001 fixed: media types are
        // case-insensitive tokens (RFC 9110) — uppercase JSON now masks.
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"password\":\"secret123\"}";

        String masked = service.maskResponseBody("/api/x", "GET", body, "application/JSON");

        JsonNode node = objectMapper.readTree(masked);
        assertEquals("***", node.get("password").asText());
    }

    @Test
    void maskJsonxAndBareJsonMimePassthrough() {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"password\":\"secret123\"}";

        assertSame(body, service.maskResponseBody("/api/x", "GET", body, "application/jsonx"));
        assertSame(body, service.maskResponseBody("/api/x", "GET", body, "json"));
    }

    @Test
    void maskProblemJsonMimeMasks() throws Exception {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"password\":\"secret123\"}";

        String masked = service.maskResponseBody("/api/x", "GET", body, "application/problem+json");

        JsonNode node = objectMapper.readTree(masked);
        assertEquals("***", node.get("password").asText());
    }

    @Test
    void maskJsonCharsetContainsProceedsAndMasks() throws Exception {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"user\":\"bob\",\"password\":\"secret123\"}";

        String masked = service.maskResponseBody("/api/x", "GET", body, "application/json;charset=UTF-8");

        JsonNode node = objectMapper.readTree(masked);
        assertEquals("***", node.get("password").asText());
        assertEquals("bob", node.get("user").asText());
    }

    @Test
    void maskDefaultFieldsNestedAndArrayWiring() throws Exception {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"user\":\"bob\",\"nested\":{\"token\":\"abc\"},\"arr\":[{\"pin\":\"9999\"}]}";

        String masked = service.maskResponseBody("/api/x", "GET", body, "application/json");

        JsonNode node = objectMapper.readTree(masked);
        assertEquals("bob", node.get("user").asText());
        assertEquals("***", node.get("nested").get("token").asText());
        assertEquals("***", node.get("arr").get(0).get("pin").asText());
    }

    @Test
    void maskFieldNameCaseSensitivePasswordNotMaskedApiKeyMasked() throws Exception {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"Password\":\"secret\",\"apiKey\":\"k\"}";

        String masked = service.maskResponseBody("/api/x", "GET", body, "application/json");

        JsonNode node = objectMapper.readTree(masked);
        assertEquals("secret", node.get("Password").asText());
        assertEquals("***", node.get("apiKey").asText());
    }

    @Test
    void maskNumericSensitiveBecomesTextStar() throws Exception {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"token\":12345}";

        String masked = service.maskResponseBody("/api/x", "GET", body, "application/json");

        JsonNode token = objectMapper.readTree(masked).get("token");
        assertTrue(token.isTextual());
        assertEquals("***", token.asText());
    }

    @Test
    void maskNoSensitiveFieldsVerbatimWhitespacePreservedSameInstance() {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{ \"user\" : \"bob\" }";

        assertSame(body, service.maskResponseBody("/api/x", "GET", body, "application/json"));
    }

    @Test
    void maskMalformedJsonPassthroughSameInstance() {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{not json";

        assertSame(body, service.maskResponseBody("/api/x", "GET", body, "application/json"));
    }

    // ---------- transformRequest / transformResponse ----------

    @Test
    void transformRequestBodyVerbatimNeverModified() {
        RequestTransformationService service = newService(Multi.createFrom().items());
        String body = "{\"password\":\"secret123\"}";

        RequestTransformationService.TransformationResult r =
                service.transformRequest("/api/x", "POST", Map.of("X-A", List.of("v")), body);

        assertSame(body, r.body());
        assertEquals(false, r.bodyModified());
        assertEquals(false, r.isModified());
        assertEquals("/api/x", r.path());
        assertEquals("POST", r.method());
    }

    @Test
    void transformResponseModifiedFlagAndNullBlankCells() {
        RequestTransformationService service = newService(Multi.createFrom().items());

        RequestTransformationService.TransformationResult masked = service.transformResponse(
                "/api/x", "GET", Map.of(), "{\"password\":\"secret123\"}", "application/json");
        assertEquals(true, masked.bodyModified());
        assertEquals(true, masked.isModified());

        RequestTransformationService.TransformationResult nullBody = service.transformResponse(
                "/api/x", "GET", Map.of(), null, "application/json");
        assertEquals(false, nullBody.bodyModified());
        assertNull(nullBody.body());

        RequestTransformationService.TransformationResult blank = service.transformResponse(
                "/api/x", "GET", Map.of(), "  ", "application/json");
        assertEquals(false, blank.bodyModified());
    }
}
