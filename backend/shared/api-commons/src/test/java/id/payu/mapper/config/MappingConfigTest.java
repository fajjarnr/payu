package id.payu.mapper.config;

import org.junit.jupiter.api.Test;
import org.springframework.asm.AnnotationVisitor;
import org.springframework.asm.ClassReader;
import org.springframework.asm.ClassVisitor;
import org.springframework.asm.Opcodes;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Attribute pins for the shared MapStruct {@link MappingConfig}
 * annotation (loop 85). @MapperConfig has CLASS retention (javap-
 * verified), so runtime reflection returns null by construction —
 * attributes are read from the class file via Spring's shaded ASM,
 * which is also how MapStruct itself consumes them. Enum attribute
 * values arrive from ASM as String[]{typeConstant, enumConstantName}.
 */
class MappingConfigTest {

    private Map<String, Object> mapperConfigAttributes() throws Exception {
        Map<String, Object> attrs = new HashMap<>();
        String path = "/" + MappingConfig.class.getName().replace('.', '/') + ".class";
        try (InputStream in = MappingConfig.class.getResourceAsStream(path)) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                    if ("Lorg/mapstruct/MapperConfig;".equals(descriptor)) {
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override
                            public void visit(String name, Object value) {
                                attrs.put(name, value);
                            }
                            @Override
                            public void visitEnum(String name, String descriptorEnum, String value) {
                                attrs.put(name, value);
                            }
                        };
                    }
                    return null;
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES | ClassReader.SKIP_CODE);
        }
        return attrs;
    }

    @Test
    void mapperConfigAttributesExactViaClassFile() throws Exception {
        Map<String, Object> attrs = mapperConfigAttributes();

        assertThat(attrs.get("componentModel")).isEqualTo("spring");
        assertThat(attrs.get("nullValueCheckStrategy")).isEqualTo("ALWAYS");
        assertThat(attrs.get("nullValuePropertyMappingStrategy")).isEqualTo("IGNORE");
        assertThat(attrs.get("unmappedTargetPolicy")).isEqualTo("WARN");
        assertThat(attrs.get("unmappedSourcePolicy")).isEqualTo("WARN");
        assertThat(attrs.get("mappingInheritanceStrategy")).isEqualTo("AUTO_INHERIT_FROM_CONFIG");
    }
}
