package com.schippernaasttilde.collab;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.jmolecules.archunit.JMoleculesArchitectureRules;
import org.jmolecules.archunit.JMoleculesDddRules;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModuleIdentifier;
import org.springframework.modulith.core.ApplicationModules;

@AnalyzeClasses(
    packages = "com.schippernaasttilde.collab",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ModularityTests {

  @ArchTest static final ArchRule ddd = JMoleculesDddRules.all().allowEmptyShould(true);

  @ArchTest
  static final ArchRule hexagonal =
      JMoleculesArchitectureRules.ensureHexagonal().allowEmptyShould(true);

  private final ApplicationModules modules = ApplicationModules.of(CollabApplication.class);

  @Test
  void modulesRespectTheirBoundaries() {
    modules.verify();
  }

  /** A package without {@code @ApplicationModule} is not checked at all, so list them here. */
  @Test
  void everyModuleIsDetected() {
    assertThat(modules.stream().map(it -> it.getIdentifier()))
        .extracting(ApplicationModuleIdentifier::toString)
        .containsExactlyInAnyOrder("shared", "auth", "assets", "messaging", "canvas", "worker");
  }
}
