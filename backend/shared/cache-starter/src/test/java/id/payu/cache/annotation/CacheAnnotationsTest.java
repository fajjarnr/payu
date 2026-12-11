package id.payu.cache.annotation;

import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AliasFor;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Annotation contracts for {@link CacheInvalidate} and {@link CacheWithTTL}
 * (loop 84). Both declare the alias pair single-sidedly (@AliasFor on
 * cacheName only); the sole consumers read cacheName() only
 * (CacheWithTTLAspect), so merged-annotation probes pin the effective
 * values the aspect actually sees for named vs positional forms.
 * Note: allEntries=true currently only logs "not implemented" in the
 * aspect — no functional invalidation is claimed here.
 */
class CacheAnnotationsTest {

    @CacheInvalidate(cacheName = "accounts", key = "#id")
    void namedInvalidate() {
    }

    @CacheInvalidate("positional")
    void positionalInvalidate() {
    }

    @CacheWithTTL(cacheName = "wallets", key = "#id", ttl = 5)
    void namedTtl() {
    }

    @CacheWithTTL(value = "orders", key = "#id", ttl = 5)
    void valuedTtl() {
    }

    @Test
    void cacheInvalidateStructureAndDefaults() throws Exception {
        assertThat(CacheInvalidate.class.getAnnotation(Target.class).value())
                .containsExactly(ElementType.METHOD);
        assertThat(CacheInvalidate.class.getAnnotation(Retention.class).value())
                .isEqualTo(RetentionPolicy.RUNTIME);
        assertThat(CacheInvalidate.class.isAnnotationPresent(Documented.class)).isTrue();

        assertThat(CacheInvalidate.class.getMethod("cacheName").getDefaultValue()).isEqualTo("");
        assertThat(CacheInvalidate.class.getMethod("value").getDefaultValue()).isEqualTo("");
        assertThat(CacheInvalidate.class.getMethod("key").getDefaultValue()).isEqualTo("");
        assertThat(CacheInvalidate.class.getMethod("allEntries").getDefaultValue()).isEqualTo(false);

        // Single-sided alias declaration (canonical Spring form).
        assertThat(CacheInvalidate.class.getMethod("cacheName").getAnnotation(AliasFor.class))
                .isNotNull()
                .satisfies(a -> assertThat(a.value()).isEqualTo("value"));
        assertThat(CacheInvalidate.class.getMethod("value").getAnnotation(AliasFor.class)).isNull();
    }

    @Test
    void cacheInvalidateMergedEffectiveValues() throws Exception {
        CacheInvalidate named = AnnotatedElementUtils.getMergedAnnotation(
                getClass().getDeclaredMethod("namedInvalidate"), CacheInvalidate.class);
        assertThat(named.cacheName()).isEqualTo("accounts");

        CacheInvalidate positional = AnnotatedElementUtils.getMergedAnnotation(
                getClass().getDeclaredMethod("positionalInvalidate"), CacheInvalidate.class);
        // Consumer reads cacheName() only — pin what the merged view actually returns.
        assertThat(positional.cacheName()).isEqualTo("positional");
        assertThat(positional.value()).isEqualTo("positional");
    }

    @Test
    void cacheWithTTLStructureAndDefaults() throws Exception {
        assertThat(CacheWithTTL.class.getMethod("cacheName").getAnnotation(AliasFor.class))
                .isNotNull()
                .satisfies(a -> assertThat(a.value()).isEqualTo("value"));
        assertThat(CacheWithTTL.class.getMethod("value").getAnnotation(AliasFor.class)).isNull();
        // ttl is required (no default).
        assertThat(CacheWithTTL.class.getMethod("ttl").getDefaultValue()).isNull();
        assertThat(CacheWithTTL.class.getMethod("timeUnit").getDefaultValue())
                .isEqualTo(TimeUnit.MINUTES);
        assertThat(CacheWithTTL.class.getMethod("staleWhileRevalidate").getDefaultValue())
                .isEqualTo(false);
        assertThat(CacheWithTTL.class.getMethod("softTtlMultiplier").getDefaultValue())
                .isEqualTo(0.5);
    }

    @Test
    void cacheWithTTLNamedAndValuedFormsMergeToSameCacheName() throws Exception {
        CacheWithTTL named = AnnotatedElementUtils.getMergedAnnotation(
                getClass().getDeclaredMethod("namedTtl"), CacheWithTTL.class);
        assertThat(named.cacheName()).isEqualTo("wallets");

        CacheWithTTL valued = AnnotatedElementUtils.getMergedAnnotation(
                getClass().getDeclaredMethod("valuedTtl"), CacheWithTTL.class);
        assertThat(valued.cacheName()).isEqualTo("orders");
        assertThat(valued.value()).isEqualTo("orders");
    }
}
