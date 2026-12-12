package id.payu.grpc.starter.config;

import id.payu.grpc.starter.interceptor.GrpcAuthInterceptor;
import id.payu.grpc.starter.interceptor.GrpcErrorHandlingInterceptor;
import id.payu.grpc.starter.interceptor.GrpcRetryInterceptor;
import id.payu.grpc.starter.interceptor.GrpcTracingInterceptor;
import io.grpc.BindableService;
import io.grpc.ClientInterceptor;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptor;
import io.grpc.netty.NettyServerBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * ApplicationContextRunner characterization of
 * {@link GrpcStarterAutoConfiguration} (loop 85) — previously zero
 * coverage for the whole auto-configuration. Named bean lookups only
 * (multiple beans per interceptor type). The grpcServer bean, which
 * build()+start()s a real server at refresh, is pinned structurally
 * plus runner-negatives — starting a socket is IT surface.
 *
 * <p>Fixed (loop 144): tracing-disabled no longer breaks startup
 * (GRPC-TRACING-DISABLE-STARTUP-001 — optional tracing qualifier);
 * server TLS branch wires transport security or fails fast instead
 * of only logging (GRPC-TLS-LOGONLY-001). The provider list omits
 * error-handling while the channel factory includes it — pinned as-is.
 */
class GrpcStarterAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(GrpcStarterAutoConfiguration.class));

    @Test
    void defaultsRegisterInterceptorsFactoryAndBuilderWithoutAuthServerOrServer() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean("grpcTracingServerInterceptor",
                    GrpcTracingInterceptor.ServerInterceptor.class)).isNotNull();
            assertThat(context.getBean("grpcErrorHandlingServerInterceptor",
                    GrpcErrorHandlingInterceptor.ServerInterceptor.class)).isNotNull();
            // No JwtDecoder bean -> auth server interceptor gated off.
            assertThat(context).doesNotHaveBean("grpcAuthServerInterceptor");
            assertThat(context.getBean("grpcTracingClientInterceptor",
                    GrpcTracingInterceptor.ClientInterceptor.class)).isNotNull();
            assertThat(context.getBean("grpcAuthClientInterceptor",
                    GrpcAuthInterceptor.ClientInterceptor.class)).isNotNull();
            assertThat(context.getBean("grpcErrorHandlingClientInterceptor",
                    GrpcErrorHandlingInterceptor.ClientInterceptor.class)).isNotNull();
            assertThat(context.getBean("grpcRetryInterceptor", GrpcRetryInterceptor.class)).isNotNull();
            assertThat(context).hasBean("grpcServerBuilder");
            // No BindableService bean -> no server start.
            assertThat(context).doesNotHaveBean("grpcServer");

            @SuppressWarnings("unchecked")
            List<ClientInterceptor> provider = context.getBean("grpcClientInterceptors", List.class);
            assertThat(provider).extracting(Object::getClass).containsExactly(
                    GrpcTracingInterceptor.ClientInterceptor.class,
                    GrpcAuthInterceptor.ClientInterceptor.class,
                    GrpcRetryInterceptor.class);

            GrpcChannelFactory factory = context.getBean("grpcChannelFactory", GrpcChannelFactory.class);
            assertThat(factory.getClientInterceptors()).extracting(Object::getClass)
                    .containsExactlyInAnyOrder(
                            GrpcTracingInterceptor.ClientInterceptor.class,
                            GrpcAuthInterceptor.ClientInterceptor.class,
                            GrpcErrorHandlingInterceptor.ClientInterceptor.class,
                            GrpcRetryInterceptor.class);
        });
    }

    @Test
    void authServerInterceptorAppearsWhenJwtDecoderPresent() {
        runner.withBean(JwtDecoder.class, () -> mock(JwtDecoder.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("grpcAuthServerInterceptor",
                            GrpcAuthInterceptor.ServerInterceptor.class)).isNotNull();
                });
    }

    @Test
    void authDisabledYieldsProviderWithoutAuth() {
        runner.withPropertyValues("payu.grpc.interceptors.auth.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("grpcAuthClientInterceptor");

                    @SuppressWarnings("unchecked")
                    List<ClientInterceptor> provider =
                            context.getBean("grpcClientInterceptors", List.class);
                    assertThat(provider).extracting(Object::getClass).containsExactly(
                            GrpcTracingInterceptor.ClientInterceptor.class,
                            GrpcRetryInterceptor.class);
                });
    }

    @Test
    void errorHandlingDisabledKeepsContextHealthy() {
        runner.withPropertyValues("payu.grpc.interceptors.error-handling.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("grpcErrorHandlingServerInterceptor");
                    assertThat(context).doesNotHaveBean("grpcErrorHandlingClientInterceptor");
                    assertThat(context).hasBean("grpcTracingServerInterceptor");
                });
    }

    @Test
    void serverDisabledSuppressesBuilderAndServerEvenWithBindableService() {
        runner.withPropertyValues("payu.grpc.server.enabled=false")
                .withBean(BindableService.class, () -> mock(BindableService.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("grpcServerBuilder");
                    assertThat(context).doesNotHaveBean("grpcServer");
                });
    }

    @Test
    void tracingDisabledContextHealthyProviderWithoutTracing() {
        // GRPC-TRACING-DISABLE-STARTUP-001 fixed: tracing qualifier is optional
        // (required=false + null-skip, like auth), so disabling tracing no
        // longer breaks startup of grpcClientInterceptors.
        runner.withPropertyValues("payu.grpc.interceptors.tracing.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("grpcTracingClientInterceptor");
                    assertThat(context).doesNotHaveBean("grpcTracingServerInterceptor");

                    @SuppressWarnings("unchecked")
                    List<ClientInterceptor> provider =
                            context.getBean("grpcClientInterceptors", List.class);
                    assertThat(provider).extracting(Object::getClass).containsExactly(
                            GrpcAuthInterceptor.ClientInterceptor.class,
                            GrpcRetryInterceptor.class);
                });
    }

    @Test
    void namedCustomBeanBacksOffButUnnamedTypeBeanDoesNot() {
        ServerInterceptor custom = mock(ServerInterceptor.class);
        runner.withBean("grpcTracingServerInterceptor", ServerInterceptor.class, () -> custom)
                .run(context -> assertThat(context.getBean("grpcTracingServerInterceptor",
                        ServerInterceptor.class)).isSameAs(custom));

        runner.withBean(ServerInterceptor.class, () -> mock(ServerInterceptor.class))
                .run(context -> {
                    // Name-based backoff: unnamed bean does not suppress the auto bean.
                    assertThat(context).hasBean("grpcTracingServerInterceptor");
                    assertThat(context.getBeansOfType(ServerInterceptor.class)).hasSize(3);
                });
    }

    @Test
    void customServerBuilderBacksOffByType() {
        ServerBuilder<?> custom = NettyServerBuilder.forPort(0);
        runner.withBean(ServerBuilder.class, () -> custom)
                .run(context -> assertThat(context.getBean(ServerBuilder.class)).isSameAs(custom));
    }

    @Test
    void tlsEnabledWithoutCertPathsFailsFastInsteadOfSilentPlaintext() {
        // GRPC-TLS-LOGONLY-001 fixed: enabled=true without certificate/key
        // paths must fail startup, never serve plaintext behind a TLS log line.
        runner.withPropertyValues("payu.grpc.server.security.enabled=true")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("certificate-path");
                });
    }

    @Test
    void tlsEnabledWithMissingCertFilesFailsFast() {
        runner.withPropertyValues(
                        "payu.grpc.server.security.enabled=true",
                        "payu.grpc.server.security.certificate-path=/nonexistent/cert.pem",
                        "payu.grpc.server.security.private-key-path=/nonexistent/key.pem")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("Failed to configure gRPC TLS");
                });
    }

    @Test
    void tlsEnabledWithValidCertFilesStartsAndRegistersBuilder(@TempDir java.nio.file.Path tempDir) throws Exception {
        // Positive path: generate a throwaway self-signed cert/key into a temp
        // dir at runtime (*.pem is gitignored repo-wide, so no fixture files).
        String openssl = findOnPath("openssl");
        org.junit.jupiter.api.Assumptions.assumeTrue(openssl != null,
                "openssl not on PATH to generate throwaway test cert");
        java.nio.file.Path cert = tempDir.resolve("cert.pem");
        java.nio.file.Path key = tempDir.resolve("key.pem");
        java.nio.file.Path opensslLog = tempDir.resolve("openssl.log");
        Process opensslProcess = new ProcessBuilder(openssl, "req", "-x509", "-newkey", "rsa:2048",
                "-keyout", key.toString(), "-out", cert.toString(),
                "-days", "3650", "-nodes", "-subj", "/CN=localhost")
                .redirectErrorStream(true)
                .redirectOutput(opensslLog.toFile())
                .start();
        boolean finished = opensslProcess.waitFor(30, java.util.concurrent.TimeUnit.SECONDS);
        assertThat(finished).as("openssl terminated within 30s; log: %s",
                java.nio.file.Files.readString(opensslLog)).isTrue();
        assertThat(opensslProcess.exitValue())
                .as("openssl rc; log: %s", java.nio.file.Files.readString(opensslLog)).isZero();
        assertThat(cert).exists();
        assertThat(key).exists();

        runner.withPropertyValues(
                        "payu.grpc.server.security.enabled=true",
                        "payu.grpc.server.security.certificate-path=" + cert,
                        "payu.grpc.server.security.private-key-path=" + key)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean("grpcServerBuilder");
                });
    }

    private static String findOnPath(String program) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }
        for (String dir : path.split(java.io.File.pathSeparator)) {
            java.io.File candidate = new java.io.File(dir, program);
            if (candidate.isFile() && candidate.canExecute()) {
                return candidate.getAbsolutePath();
            }
        }
        return null;
    }

    @Test
    void grpcServerStructuralConditionsPinned() throws Exception {
        assertThat(GrpcStarterAutoConfiguration.class.isAnnotationPresent(AutoConfiguration.class))
                .isTrue();
        assertThat(GrpcStarterAutoConfiguration.class.getAnnotation(ConditionalOnClass.class).value())
                .containsExactly(ServerInterceptor.class, ClientInterceptor.class);

        var method = GrpcStarterAutoConfiguration.class.getMethod("grpcServer",
                ServerBuilder.class, List.class, List.class);
        assertThat(method.getAnnotation(Bean.class).destroyMethod()).isEqualTo("shutdown");
        assertThat(method.getAnnotation(ConditionalOnProperty.class).prefix())
                .isEqualTo("payu.grpc.server");
        assertThat(method.getAnnotation(ConditionalOnProperty.class).name())
                .containsExactly("enabled");
        assertThat(method.getAnnotation(ConditionalOnProperty.class).matchIfMissing()).isTrue();
        assertThat(method.getAnnotation(ConditionalOnProperty.class).havingValue())
                .isEqualTo("true");
        assertThat(method.getAnnotation(ConditionalOnBean.class).value())
                .containsExactly(BindableService.class);
        assertThat(method.getAnnotation(ConditionalOnMissingBean.class).name())
                .containsExactly("grpcServer");
    }
}
