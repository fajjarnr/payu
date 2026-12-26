package id.payu.logging.filter;

import io.micrometer.context.ContextRegistry;
import io.micrometer.context.integration.Slf4jThreadLocalAccessor;
import reactor.core.publisher.Hooks;
import reactor.util.context.Context;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Enables Reactor automatic ThreadLocal propagation for MDC once per JVM
 * (LOGGING-WEBFLUX-MDC-001) and merges MDC values into the Reactor Context.
 */
final class ReactiveMdcPropagation {

    private static final AtomicBoolean ENABLED = new AtomicBoolean();

    private ReactiveMdcPropagation() {
    }

    static void enable() {
        if (!ENABLED.compareAndSet(false, true)) {
            return;
        }
        ContextRegistry registry = ContextRegistry.getInstance();
        boolean registered = registry.getThreadLocalAccessors().stream()
                .anyMatch(accessor -> Slf4jThreadLocalAccessor.KEY.equals(accessor.key()));
        if (!registered) {
            registry.registerThreadLocalAccessor(new Slf4jThreadLocalAccessor());
        }
        if (!Hooks.isAutomaticContextPropagationEnabled()) {
            Hooks.enableAutomaticContextPropagation();
        }
    }

    @SuppressWarnings("unchecked")
    static Context mergeMdc(Context context, Map<String, String> values) {
        Map<String, String> existing = context.getOrDefault(
                Slf4jThreadLocalAccessor.KEY, Map.of());
        Map<String, String> merged = new HashMap<>(existing);
        values.forEach((key, value) -> {
            if (key != null && value != null) {
                merged.put(key, value);
            }
        });
        return context.put(Slf4jThreadLocalAccessor.KEY, Map.copyOf(merged));
    }
}
