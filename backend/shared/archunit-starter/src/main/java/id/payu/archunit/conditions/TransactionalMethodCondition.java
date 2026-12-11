package id.payu.archunit.conditions;

import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.util.Arrays;
import java.util.List;

/**
 * ArchUnit condition to check if a method is annotated with @Transactional.
 *
 * <p>Supports both Spring's @Transactional and Jakarta's @Transactional.
 *
 * @author PayU Architecture Team
 * @version 1.0.0
 */
public class TransactionalMethodCondition extends ArchCondition<JavaMethod> {

    private static final List<String> TRANSACTIONAL_ANNOTATIONS = Arrays.asList(
            "org.springframework.transaction.annotation.Transactional",
            "jakarta.transaction.Transactional"
    );

    private final boolean allowReadOnly;

    public TransactionalMethodCondition() {
        this(false);
    }

    /**
     * Creates a condition that checks for @Transactional annotation.
     *
     * @param allowReadOnly if true, readOnly=true is acceptable; if false, requires readOnly=false or not set
     */
    public TransactionalMethodCondition(boolean allowReadOnly) {
        super("be annotated with @Transactional" + (allowReadOnly ? " (read-only allowed)" : ""));
        this.allowReadOnly = allowReadOnly;
    }

    @Override
    public void check(JavaMethod method, ConditionEvents events) {
        boolean hasTransactional = TRANSACTIONAL_ANNOTATIONS.stream()
                .anyMatch(annotation -> method.isAnnotatedWith(annotation));

        if (!hasTransactional) {
            events.add(SimpleConditionEvent.violated(method,
                    String.format("Method %s.%s is not annotated with @Transactional",
                            method.getOwner().getName(), method.getName())));
            return;
        }

        if (!allowReadOnly) {
            boolean isReadOnly = method.getAnnotations().stream()
                    .anyMatch(annotation -> TRANSACTIONAL_ANNOTATIONS.contains(annotation.getRawType().getName())
                            && annotation.get("readOnly").filter(Boolean.TRUE::equals).isPresent());

            if (isReadOnly) {
                events.add(SimpleConditionEvent.violated(method,
                        String.format("Method %s.%s has @Transactional(readOnly=true) but write operation detected",
                                method.getOwner().getName(), method.getName())));
            }
        }
    }
}
