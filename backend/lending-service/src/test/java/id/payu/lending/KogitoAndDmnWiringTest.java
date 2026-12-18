package id.payu.lending;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies ADR-0048 GAP-015/048 wiring: DMN files exist on classpath,
 * the KogitoRuntime stub CR stays OUT of base kustomization (deliberately
 * dropped by 212904e65 — absent Kogito operator, Argo patch path
 * irreconcilable; CRD dropped earlier by 970551bcd — AppProject
 * Namespace-only whitelist), and fork is removed.
 */
class KogitoAndDmnWiringTest {

    @Test
    void dmnFilesExistOnClasspath() {
        assertTrue(new ClassPathResource("rules/dmn/pricing.dmn").exists(), "pricing.dmn must exist");
        assertTrue(new ClassPathResource("rules/dmn/eligibility.dmn").exists(), "eligibility.dmn must exist");
        assertTrue(new ClassPathResource("rules/credit_scoring.drl").exists(), "credit_scoring.drl must stay");
    }

    private static Path repoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            if (Files.isRegularFile(dir.resolve("backend/pom.xml"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("repository root with backend/pom.xml not found");
    }

    @Test
    void kogitoRuntimeStubExcludedFromKustomization() throws Exception {
        Path kustomize = repoRoot().resolve("infrastructure/workloads/base/loan-origination-process/kustomization.yaml");
        assertTrue(Files.exists(kustomize), "kustomization.yaml must exist");
        String content = Files.readString(kustomize);
        assertFalse(content.contains("kogito-runtime.yaml"), "kogito stub CR must stay out of base kustomization (212904e65: absent Kogito operator)");
        assertFalse(content.contains("kogito-crd.yaml"), "kogito CRD must stay out of per-env sync (970551bcd: AppProject Namespace-only whitelist)");
        assertFalse(content.contains("not applied by default"), "old comment must be removed");
    }

    @Test
    void lendingRulesForkDeleted() {
        Path fork = repoRoot().resolve("backend/lending-rules");
        assertFalse(Files.exists(fork), "backend/lending-rules fork must be deleted per ADR-0048 step 6");
        Path pom = repoRoot().resolve("backend/pom.xml");
        try {
            String pomContent = Files.readString(pom);
            assertFalse(pomContent.contains("<module>lending-rules</module>"), "parent pom must not reference lending-rules");
        } catch (Exception e) {
            fail(e);
        }
    }
}
