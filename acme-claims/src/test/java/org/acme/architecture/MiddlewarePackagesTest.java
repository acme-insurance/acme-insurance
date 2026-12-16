package org.acme.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ADR 0008: the audit and prompt version packages live only in acme-middleware. The test imports
 * only the classes compiled in acme-claims, not the acme-middleware jar.
 */
class MiddlewarePackagesTest {

    private static final ArchRule RULE = noClasses().should().resideInAnyPackage("org.acme.audit..", "org.acme.promptversion..")
            .allowEmptyShould(false);

    @TempDir
    Path fixtureClasses;

    @Test
    void claimsDoesNotContainMiddlewareClasses() throws URISyntaxException {
        Path classes = Path.of(org.acme.claims.ClaimEntity.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        JavaClasses imported = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPath(classes);

        assertThat(imported).isNotEmpty();
        RULE.check(imported);
    }

    @Test
    void auditClassInClaimsFailsTheRule() throws IOException {
        Path file = fixtureClasses.resolve("org/acme/audit/MisplacedFixture.class");
        Files.createDirectories(file.getParent());
        Files.write(file, ClassFile.of().build(ClassDesc.of("org.acme.audit.MisplacedFixture"), builder -> { }));

        JavaClasses imported = new ClassFileImporter().importPath(fixtureClasses);

        assertThatThrownBy(() -> RULE.check(imported))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("org.acme.audit.MisplacedFixture");
    }
}
