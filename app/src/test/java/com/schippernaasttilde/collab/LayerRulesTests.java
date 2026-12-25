package com.schippernaasttilde.collab;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.vavr.control.Either;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Transactional;

/** The layer table from the shared contracts doc. */
class LayerRulesTests {

  private static final String ROOT = "com.schippernaasttilde.collab.";
  private static final String[] PLAIN_JAVA = {
    "java..", "org.jmolecules..", ROOT + "shared.domain.."
  };

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(new ImportOption.DoNotIncludeTests())
          .importPackages("com.schippernaasttilde.collab");

  @ParameterizedTest
  @ValueSource(strings = {"auth", "assets", "messaging", "canvas", "worker"})
  void layersOnlyUseWhatTheyMay(String name) {
    var module = ROOT + name;

    classes()
        .that()
        .resideInAPackage(module + ".domain..")
        .should()
        .onlyDependOnClassesThat(
            resideInAnyPackage(PLAIN_JAVA)
                .or(resideInAnyPackage("io.vavr..", module + ".domain..")))
        .allowEmptyShould(true)
        .check(CLASSES);

    // The module's own root package is allowed: application services create its integration events.
    // Another module's root package is not: that needs a port and an adapter.out.modules adapter.
    classes()
        .that()
        .resideInAPackage(module + ".application..")
        .should()
        .onlyDependOnClassesThat(
            resideInAnyPackage(PLAIN_JAVA)
                .or(
                    resideInAnyPackage(
                        "io.vavr..",
                        "org.slf4j..",
                        "org.springframework.stereotype..",
                        "org.springframework.transaction.annotation..",
                        ROOT + "shared..",
                        module,
                        module + ".domain..",
                        module + ".application..")))
        .allowEmptyShould(true)
        .check(CLASSES);

    noClasses()
        .that()
        .resideInAPackage(module + ".adapter.in..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            module + ".domain.repository..",
            module + ".application.port.out..",
            module + ".application.service..",
            module + ".adapter.out..")
        .allowEmptyShould(true)
        .check(CLASSES);

    noClasses()
        .that()
        .resideInAPackage(module + ".adapter.out..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            module + ".application.port.in..",
            module + ".application.service..",
            module + ".adapter.in..")
        .allowEmptyShould(true)
        .check(CLASSES);

    classes()
        .that()
        .resideInAPackage(module)
        .should()
        .onlyDependOnClassesThat(
            resideInAnyPackage(PLAIN_JAVA)
                .or(
                    resideInAnyPackage(
                        ROOT + "shared..", "org.springframework.modulith..", module)))
        .check(CLASSES);
  }

  @Test
  void eitherIsNeverReturnedFromASpringTransaction() {
    methods()
        .that()
        .haveRawReturnType(Either.class)
        .should()
        .notBeAnnotatedWith(Transactional.class)
        .andShould()
        .beDeclaredInClassesThat(
            describe(
                "are not annotated with Spring's @Transactional",
                it -> !it.isAnnotatedWith(Transactional.class)))
        .because("Spring commits when a method returns Left; use @UseCaseTransaction")
        .allowEmptyShould(true)
        .check(CLASSES);
  }
}
