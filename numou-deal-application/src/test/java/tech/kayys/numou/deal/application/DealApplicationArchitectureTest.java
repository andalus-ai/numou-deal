package tech.kayys.numou.deal.application;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "tech.kayys.numou.deal.application")
class DealApplicationArchitectureTest {

    @ArchTest
    static final ArchRule application_must_not_depend_on_infrastructure_or_inbound_frameworks =
            noClasses().that().resideInAPackage("tech.kayys.numou.deal.application..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "tech.kayys.numou.deal.adapter..",
                            "tech.kayys.numou.deal.infrastructure..",
                            "tech.kayys.numou.deal.persistence..",
                            "tech.kayys.numou.deal.rest..",
                            "org.springframework..",
                            "io.quarkus..",
                            "jakarta.enterprise..",
                            "jakarta.inject..",
                            "java.sql..",
                            "javax.sql..");
}
