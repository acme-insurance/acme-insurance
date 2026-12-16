package org.acme.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.reflect.AccessFlag;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves that the ADR 0008 middleware rule fails on a violation. acme-middleware cannot depend on
 * acme-claims, so the test writes a class file that refers to an acme-claims class.
 */
class MiddlewareRuleViolationTest {

    @TempDir
    Path classes;

    @Test
    void middlewareClassUsingClaimsClassFailsTheRule() throws IOException {
        Path file = classes.resolve("org/acme/audit/ViolatingFixture.class");
        Files.createDirectories(file.getParent());
        byte[] bytes = ClassFile.of().build(ClassDesc.of("org.acme.audit.ViolatingFixture"), builder ->
                builder.withField("claim", ClassDesc.of("org.acme.claims.ClaimEntity"), AccessFlag.PRIVATE.mask()));
        Files.write(file, bytes);

        JavaClasses imported = new ClassFileImporter().importPath(classes);

        assertThatThrownBy(() -> MiddlewareArchitectureTest.middlewareDoesNotDependOnOtherModules.check(imported))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("org.acme.audit.ViolatingFixture")
                .hasMessageContaining("org.acme.claims.ClaimEntity");
    }
}
