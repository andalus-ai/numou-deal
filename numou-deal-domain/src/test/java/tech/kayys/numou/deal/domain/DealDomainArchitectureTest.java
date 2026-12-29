package tech.kayys.numou.deal.domain;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "tech.kayys.numou.deal.domain")
class DealDomainArchitectureTest {

    @ArchTest
    static final ArchRule domain_must_not_depend_on_application_or_adapters =
            noClasses().that().resideInAPackage("tech.kayys.numou.deal.domain..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "tech.kayys.numou.deal.application..",
                            "tech.kayys.numou.deal.adapter..",
                            "tech.kayys.numou.deal.infrastructure..",
                            "tech.kayys.numou.deal.persistence..",
                            "org.springframework..",
                            "io.quarkus..",
                            "jakarta.enterprise..",
                            "jakarta.inject..",
                            "java.sql..",
                            "javax.sql..");
}
