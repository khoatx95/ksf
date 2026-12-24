package app;

import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import org.junit.jupiter.api.Test;

/** The hexagonal architecture of the product. Locked by the factory. */
class ArchitectureTest {

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("app");

  @Test
  void dependenciesPointInwards() {
    layeredArchitecture()
        .consideringOnlyDependenciesInLayers()
        .withOptionalLayers(true)
        .layer("domain")
        .definedBy("app.domain..")
        .layer("application")
        .definedBy("app.application..")
        .layer("adapter")
        .definedBy("app.adapter..")
        .layer("bootstrap")
        .definedBy("app.bootstrap..")
        .whereLayer("bootstrap")
        .mayNotBeAccessedByAnyLayer()
        .whereLayer("adapter")
        .mayOnlyBeAccessedByLayers("bootstrap")
        .whereLayer("application")
        .mayOnlyBeAccessedByLayers("adapter", "bootstrap")
        .check(CLASSES);
  }

  @Test
  void domainAndApplicationNeedNoFramework() {
    ArchRuleDefinition.noClasses()
        .that()
        .resideInAnyPackage("app.domain..", "app.application..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "org.springframework..", "jakarta..", "com.fasterxml..", "tools.jackson..")
        .allowEmptyShould(true)
        .check(CLASSES);
  }

  @Test
  void packagesHaveNoCycles() {
    slices().matching("app.(**)").should().beFreeOfCycles().allowEmptyShould(true).check(CLASSES);
  }

  @Test
  void inboundAndOutboundAdaptersAreIndependent() {
    slices()
        .matching("app.adapter.(*)..")
        .should()
        .notDependOnEachOther()
        .allowEmptyShould(true)
        .check(CLASSES);
  }
}
