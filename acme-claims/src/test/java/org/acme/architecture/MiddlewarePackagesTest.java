package org.acme.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import java.net.URISyntaxException;
import java.nio.file.Path;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * ADR 0008: the audit and prompt version packages live only in acme-middleware. The test imports
 * only the classes compiled in acme-claims, not the acme-middleware jar.
 */
class MiddlewarePackagesTest {

    @Test
    void claimsDoesNotContainMiddlewareClasses() throws URISyntaxException {
        Path classes = Path.of(org.acme.claims.ClaimEntity.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        JavaClasses imported = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPath(classes);
        ArchRule rule = noClasses().should().resideInAnyPackage("org.acme.audit..", "org.acme.promptversion..")
                .allowEmptyShould(true);
        rule.check(imported);
    }
}
