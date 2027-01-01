package org.acme.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * ADR 0008: the middleware packages depend on no other Acme module than acme-identity (ADR 0019). The Maven Enforcer rule in
 * the pom checks the artifacts, these rules check the compiled classes.
 */
@AnalyzeClasses(packages = {"org.acme.audit", "org.acme.promptversion", "org.acme.time", "org.acme.llm", "org.acme.tokenusage", "org.acme.agentcall", "org.acme.messaging"}, importOptions = ImportOption.DoNotIncludeTests.class)
class MiddlewareArchitectureTest {

    @ArchTest
    static final ArchRule middlewareDoesNotDependOnOtherModules = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.acme.api..", "org.acme.claims..", "org.acme.pricing..", "org.acme.crm..")
            .allowEmptyShould(false);
}
