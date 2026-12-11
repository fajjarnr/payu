package id.payu.backoffice.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.backoffice.interfaces.dto.ApiResponse;
import id.payu.backoffice.interfaces.dto.TaskTransitionRequest;
import id.payu.shared.restclient.PayuRestClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Plain-instantiation characterization of TaskInboxController (backoffice-service).
 *
 * <p>No prior TaskInbox controller test exists. Backoffice envelope is a
 * RECORD (success()/data()/error().code()/message()); meta requestId is
 * random "req-" prefixed. The two restClient overloads matter: GET uses the
 * ParameterizedTypeReference overload, POST uses the Class overload
 * (Map.class) — stubbing the wrong one yields a masked 502. kogitoTaskApiUrl
 * is set by reflection. resolveTaskUser: non-empty param verbatim (blank " "
 * passes; only isEmpty falls through), else auth name (null-checked only, so
 * "" is verbatim), else "unknown". Null transitionId with outputData fails
 * inside Map.of within the try -> 502 before the client call; a null REQUEST
 * dereferences in the log line before the try and is HTTP-unreachable
 * (@Valid @RequestBody) — deliberately not pinned. BYPASSED: @PreAuthorize,
 * @Valid, @RequestParam binding, @Value injection.
 */
class TaskInboxControllerTest {

    private static final String BASE = "http://loan-test:9080";

    private TaskInboxController controller;
    private PayuRestClient restClient;

    @BeforeEach
    void setUp() {
        restClient = mock(PayuRestClient.class);
        controller = new TaskInboxController(restClient);
        ReflectionTestUtils.setField(controller, "kogitoTaskApiUrl", BASE);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void setAuthName(String name) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null));
    }

    private ArgumentCaptor<String> stubPendingOk(List<Map<String, Object>> tasks) {
        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        doReturn(ResponseEntity.ok(tasks)).when(restClient)
                .get(eq("kogito-task-api"), url.capture(), any(ParameterizedTypeReference.class));
        return url;
    }

    // ---------- resolveTaskUser via pending URL ----------

    @Test
    void pendingParamWinsOverAuthCompeting() {
        setAuthName("auth-user");
        List<Map<String, Object>> tasks = List.of(Map.of("id", "t1"));
        ArgumentCaptor<String> url = stubPendingOk(tasks);

        ResponseEntity<ApiResponse<List<Map<String, Object>>>> r = controller.getPendingTasks("john");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().success());
        assertNull(r.getBody().error());
        assertSame(tasks, r.getBody().data());
        assertTrue(r.getBody().meta().requestId().startsWith("req-"));
        assertEquals(BASE + "/usertasks/instance?user=john", url.getValue());
    }

    @Test
    void pendingEmptyParamFallsToAuthName() {
        setAuthName("john");
        ArgumentCaptor<String> url = stubPendingOk(List.of());

        controller.getPendingTasks("");

        assertEquals(BASE + "/usertasks/instance?user=john", url.getValue());
    }

    @Test
    void pendingNullParamFallsToAuthName() {
        setAuthName("john");
        ArgumentCaptor<String> url = stubPendingOk(List.of());

        controller.getPendingTasks(null);

        assertEquals(BASE + "/usertasks/instance?user=john", url.getValue());
    }

    @Test
    void pendingBlankParamVerbatimIsEmptyOnly() {
        setAuthName("john");
        ArgumentCaptor<String> url = stubPendingOk(List.of());

        controller.getPendingTasks(" ");

        assertEquals(BASE + "/usertasks/instance?user= ", url.getValue());
    }

    @Test
    void pendingNoAuthUnknown() {
        ArgumentCaptor<String> url = stubPendingOk(List.of());

        controller.getPendingTasks(null);

        assertEquals(BASE + "/usertasks/instance?user=unknown", url.getValue());
    }

    @Test
    void pendingAuthNullNameUnknown() {
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(null);
        SecurityContextHolder.getContext().setAuthentication(auth);
        ArgumentCaptor<String> url = stubPendingOk(List.of());

        controller.getPendingTasks(null);

        assertEquals(BASE + "/usertasks/instance?user=unknown", url.getValue());
    }

    @Test
    void pendingAuthEmptyNameVerbatim() {
        setAuthName("");
        ArgumentCaptor<String> url = stubPendingOk(List.of());

        controller.getPendingTasks(null);

        assertEquals(BASE + "/usertasks/instance?user=", url.getValue());
    }

    // ---------- pending 502 ----------

    @Test
    void pendingException502MessageEmbedded() {
        doThrow(new RuntimeException("conn refused")).when(restClient)
                .get(eq("kogito-task-api"), anyString(), any(ParameterizedTypeReference.class));

        ResponseEntity<ApiResponse<List<Map<String, Object>>>> r = controller.getPendingTasks("john");

        assertEquals(HttpStatus.BAD_GATEWAY, r.getStatusCode());
        assertFalse(r.getBody().success());
        assertNull(r.getBody().data());
        assertEquals("KOGITO_UNAVAILABLE", r.getBody().error().code());
        assertEquals("Kogito task API unavailable: conn refused", r.getBody().error().message());
    }

    @Test
    void pendingNullMessageException502LiteralNull() {
        doThrow(new RuntimeException()).when(restClient)
                .get(eq("kogito-task-api"), anyString(), any(ParameterizedTypeReference.class));

        ResponseEntity<ApiResponse<List<Map<String, Object>>>> r = controller.getPendingTasks("john");

        assertEquals(HttpStatus.BAD_GATEWAY, r.getStatusCode());
        assertEquals("Kogito task API unavailable: null", r.getBody().error().message());
    }

    // ---------- transitionTask ----------

    @Test
    void transitionWithOutputDataTwoEntryMapUrlAndClass() {
        setAuthName("john");
        Map<String, Object> respBody = Map.of("state", "COMPLETED");
        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        doReturn(ResponseEntity.ok(respBody)).when(restClient)
                .post(eq("kogito-task-api"), url.capture(), body.capture(), eq(Map.class));
        TaskTransitionRequest request = new TaskTransitionRequest("complete", Map.of("approved", true));

        ResponseEntity<ApiResponse<Map<String, Object>>> r =
                controller.transitionTask("task-77", request, null);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(respBody, r.getBody().data());
        assertEquals(BASE + "/usertasks/instance/task-77/transition?user=john", url.getValue());
        assertEquals(Map.of("transitionId", "complete", "outputData", Map.of("approved", true)), body.getValue());
        verify(restClient).post(eq("kogito-task-api"), anyString(), any(), eq(Map.class));
    }

    @Test
    void transitionNullOutputDataSingleEntryMapParamWins() {
        setAuthName("john");
        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        doReturn(ResponseEntity.ok(Map.of())).when(restClient)
                .post(eq("kogito-task-api"), url.capture(), body.capture(), eq(Map.class));

        controller.transitionTask("task/odd 1", new TaskTransitionRequest("claim", null), "officer-1");

        assertEquals(BASE + "/usertasks/instance/task/odd 1/transition?user=officer-1", url.getValue());
        assertEquals(Map.of("transitionId", "claim"), body.getValue());
    }

    @Test
    void transitionNullTransitionId502BeforeRestCall() {
        TaskTransitionRequest request = new TaskTransitionRequest(null, Map.of("k", "v"));

        ResponseEntity<ApiResponse<Map<String, Object>>> r =
                controller.transitionTask("task-1", request, "john");

        assertEquals(HttpStatus.BAD_GATEWAY, r.getStatusCode());
        assertEquals("KOGITO_UNAVAILABLE", r.getBody().error().code());
        assertTrue(r.getBody().error().message().startsWith("Kogito task API unavailable: "));
        verifyNoInteractions(restClient);
    }

    @Test
    void transitionException502MessageEmbedded() {
        doThrow(new RuntimeException("timeout")).when(restClient)
                .post(eq("kogito-task-api"), anyString(), any(), eq(Map.class));

        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.transitionTask(
                "task-1", new TaskTransitionRequest("complete", null), "john");

        assertEquals(HttpStatus.BAD_GATEWAY, r.getStatusCode());
        assertEquals("KOGITO_UNAVAILABLE", r.getBody().error().code());
        assertEquals("Kogito task API unavailable: timeout", r.getBody().error().message());
        assertNull(r.getBody().data());
    }
}
