package id.payu.mapper.spi;

import org.junit.jupiter.api.Test;
import org.springframework.asm.ClassReader;
import org.springframework.asm.ClassVisitor;
import org.springframework.asm.MethodVisitor;
import org.springframework.asm.Opcodes;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Structural contract pins for the {@link BaseMapper} SPI interface
 * (loop 85): exact method set, generic type variables E/D in order.
 * @MappingTarget has CLASS retention (javap-verified) so runtime
 * reflection cannot see it — parameter annotations on the update
 * methods are read from the class file via Spring's shaded ASM.
 */
class BaseMapperTest {

    private static final String MAPPING_TARGET = "Lorg/mapstruct/MappingTarget;";

    /** methodName -> parameter index -> annotation descriptors present on that parameter. */
    private Map<String, Map<Integer, List<String>>> parameterAnnotations() throws Exception {
        Map<String, Map<Integer, List<String>>> result = new HashMap<>();
        try (InputStream in = BaseMapper.class.getResourceAsStream(
                "/" + BaseMapper.class.getName().replace('.', '/') + ".class")) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    Map<Integer, List<String>> params = new HashMap<>();
                    result.put(name, params);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public org.springframework.asm.AnnotationVisitor visitParameterAnnotation(
                                int parameter, String descriptorAnno, boolean visible) {
                            params.computeIfAbsent(parameter, k -> new java.util.ArrayList<>())
                                    .add(descriptorAnno);
                            return null;
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return result;
    }

    private Method method(String name, Class<?>... params) throws Exception {
        return BaseMapper.class.getMethod(name, params);
    }

    @Test
    void declaresExactlyEightAbstractMethods() {
        assertThat(BaseMapper.class.getDeclaredMethods()).hasSize(8);
        assertThat(BaseMapper.class.getDeclaredMethods())
                .allSatisfy(m -> assertThat(java.lang.reflect.Modifier.isAbstract(m.getModifiers()))
                        .isTrue());
    }

    @Test
    void typeVariablesAreEThenD() {
        var vars = BaseMapper.class.getTypeParameters();
        assertThat(vars).hasSize(2);
        assertThat(vars[0].getName()).isEqualTo("E");
        assertThat(vars[1].getName()).isEqualTo("D");
    }

    @SuppressWarnings("rawtypes")
    @Test
    void singleMappingSignaturesUseGenericTypes() throws Exception {
        assertThat(method("toEntity", Object.class).getGenericReturnType().getTypeName()).isEqualTo("E");
        assertThat(method("toDomain", Object.class).getGenericReturnType().getTypeName()).isEqualTo("D");
        assertThat(((ParameterizedType) method("toDomainList", List.class).getGenericReturnType())
                .getActualTypeArguments()[0].getTypeName()).isEqualTo("D");
        assertThat(((ParameterizedType) method("toEntityList", List.class).getGenericReturnType())
                .getActualTypeArguments()[0].getTypeName()).isEqualTo("E");
        assertThat(((ParameterizedType) method("toDomainSet", Set.class).getGenericReturnType())
                .getActualTypeArguments()[0].getTypeName()).isEqualTo("D");
        assertThat(((ParameterizedType) method("toEntitySet", Set.class).getGenericReturnType())
                .getActualTypeArguments()[0].getTypeName()).isEqualTo("E");
    }

    @Test
    void updateMethodsCarryMappingTargetOnSecondParameterInClassFile() throws Exception {
        Map<String, Map<Integer, List<String>>> params = parameterAnnotations();

        assertThat(params.get("updateEntityFromDomain").get(1)).contains(MAPPING_TARGET);
        assertThat(params.get("updateEntityFromDomain").getOrDefault(0, List.of()))
                .doesNotContain(MAPPING_TARGET);
        assertThat(params.get("updateDomainFromEntity").get(1)).contains(MAPPING_TARGET);
        assertThat(params.get("updateDomainFromEntity").getOrDefault(0, List.of()))
                .doesNotContain(MAPPING_TARGET);
        // No other method carries MappingTarget anywhere.
        assertThat(params.values().stream()
                .flatMap(m -> m.values().stream())
                .filter(descs -> descs.contains(MAPPING_TARGET))
                .count()).isEqualTo(2);
    }

    @Test
    void mappingTargetRetentionIsClass() {
        // Documents why ASM is needed: CLASS retention is invisible at runtime.
        assertThat(org.mapstruct.MappingTarget.class
                .getAnnotation(java.lang.annotation.Retention.class).value())
                .isEqualTo(java.lang.annotation.RetentionPolicy.CLASS);
    }
}
