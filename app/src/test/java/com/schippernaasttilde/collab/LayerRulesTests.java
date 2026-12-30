package com.schippernaasttilde.collab;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.constructors;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.ValueObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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

  /**
   * The application layer maps between the domain and the ports. jMolecules checks this too, but
   * only for packages that carry a label.
   */
  @ParameterizedTest
  @ValueSource(strings = {"auth", "assets", "messaging", "canvas", "worker"})
  void onlyTheApplicationLayerKnowsTheDomain(String name) {
    var module = ROOT + name;
    noClasses()
        .that()
        .resideInAnyPackage(module, module + ".application.port..", module + ".adapter..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage(module + ".domain..")
        .check(CLASSES);
  }

  /** The generated interfaces carry the mappings, so an endpoint the spec lacks cannot exist. */
  @Test
  void endpointsOnlyComeFromTheSpec() {
    noMethods()
        .that()
        .areDeclaredInClassesThat()
        .areAnnotatedWith(RestController.class)
        .and()
        .areDeclaredInClassesThat()
        .areNotAssignableTo(ErrorController.class) // nobody calls /error
        .should()
        .beMetaAnnotatedWith(RequestMapping.class)
        .check(CLASSES);
  }

  /** Aggregates without validateThenCreate, and what makes them instead. */
  private static final Map<String, String> MADE_FROM_VALID_OBJECTS =
      Map.of(
          "Invitation", "send",
          "Membership", "join",
          "Session", "start",
          "CanvasExport", "request",
          "CommentThread", "start",
          "Message", "post");

  /** Value objects that have nothing to check themselves, and why. */
  private static final Map<String, String> NEEDS_NO_GUARD =
      Map.of("NotificationSettings", "its quiet hours check themselves");

  @Test
  void aggregatesAreOnlyMadeByTheirFactories() {
    constructors()
        .that()
        .areDeclaredInClassesThat()
        .areAnnotatedWith(AggregateRoot.class)
        .should()
        .bePrivate()
        .check(CLASSES);

    classes()
        .that()
        .areAnnotatedWith(AggregateRoot.class)
        .should(
            comply(
                "have validateThenCreate, or be listed with another factory",
                it ->
                    has(it, "validateThenCreate")
                        || has(it, MADE_FROM_VALID_OBJECTS.get(it.getSimpleName()))))
        .because("an aggregate that takes unchecked input has to collect every error")
        .check(CLASSES);
  }

  /** Aggregates that anyone in the application layer may make, and why. */
  private static final Map<String, String> NEEDS_NO_FACTORY =
      Map.of("Membership", "its id is that of the workspace and the user");

  /** A new aggregate needs an id, and so an IdGenerator. Only its factory class has one for it. */
  @Test
  void aggregatesWithAGeneratedIdComeFromTheirFactory() {
    methods()
        .that()
        .areDeclaredInClassesThat()
        .areAnnotatedWith(AggregateRoot.class)
        .and(describe("make an aggregate", LayerRulesTests::makesAnAggregate))
        .should(onlyBeCalledByTheFactory())
        .because("the factory is the one place that adds the id and the time")
        .check(CLASSES);
  }

  private static boolean makesAnAggregate(JavaMethod method) {
    var type = method.getRawReturnType();
    var isStatic = method.getModifiers().contains(JavaModifier.STATIC);
    return method.getModifiers().contains(JavaModifier.PUBLIC)
        && !method.getName().equals("restore")
        && (type.equals(method.getOwner())
            || isStatic
                && (type.isEquivalentTo(Either.class) || type.isEquivalentTo(Validation.class)));
  }

  private static String factoryOf(JavaClass aggregate) {
    return aggregate.getPackageName().replaceFirst("model$", "factory")
        + "."
        + aggregate.getSimpleName()
        + "Factory";
  }

  private static ArchCondition<JavaMethod> onlyBeCalledByTheFactory() {
    return new ArchCondition<>("only be called by the factory of the aggregate") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        var aggregate = method.getOwner();
        if (NEEDS_NO_FACTORY.containsKey(aggregate.getSimpleName())) {
          return;
        }
        method.getAccessesToSelf().stream()
            .filter(it -> !it.getOriginOwner().equals(aggregate))
            .filter(it -> !it.getOriginOwner().getName().equals(factoryOf(aggregate)))
            .forEach(it -> events.add(SimpleConditionEvent.violated(method, it.getDescription())));
      }
    };
  }

  /** The constructor of a record is as visible as the record, so it has to refuse by itself. */
  @Test
  void valueObjectsRefuseInvalidValues() {
    classes()
        .that()
        .areAnnotatedWith(ValueObject.class)
        .should(
            comply(
                "throw in the constructor when they have validateThenCreate",
                it ->
                    !has(it, "validateThenCreate")
                        || refusesValues(it)
                        || NEEDS_NO_GUARD.containsKey(it.getSimpleName())))
        .because("a public constructor is a way around validateThenCreate")
        .check(CLASSES);
  }

  @Test
  void everyListedDomainTypeIsStillAnException() {
    var withoutValidation =
        CLASSES.stream()
            .filter(it -> it.isAnnotatedWith(AggregateRoot.class))
            .filter(it -> !has(it, "validateThenCreate"))
            .map(JavaClass::getSimpleName);
    var withoutGuard =
        CLASSES.stream()
            .filter(it -> it.isAnnotatedWith(ValueObject.class))
            .filter(it -> has(it, "validateThenCreate") && !refusesValues(it))
            .map(JavaClass::getSimpleName);

    assertThat(withoutValidation).containsAll(MADE_FROM_VALID_OBJECTS.keySet());
    assertThat(withoutGuard).containsAll(NEEDS_NO_GUARD.keySet());
  }

  @Test
  void validateThenCreateReturnsAValidation() {
    methods()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ROOT + "*.domain..")
        .and()
        .haveNameStartingWith("validateThenCreate")
        .should()
        .bePublic()
        .andShould()
        .beStatic()
        .andShould()
        .haveRawReturnType(Validation.class)
        .check(CLASSES);
  }

  private static ArchCondition<JavaClass> comply(String rule, Predicate<JavaClass> complies) {
    return new ArchCondition<>(rule) {
      @Override
      public void check(JavaClass type, ConditionEvents events) {
        if (!complies.test(type)) {
          events.add(SimpleConditionEvent.violated(type, type.getName() + " does not " + rule));
        }
      }
    };
  }

  private static boolean has(JavaClass type, String method) {
    return type.getMethods().stream().anyMatch(it -> it.getName().equals(method));
  }

  private static boolean refusesValues(JavaClass type) {
    return type.getConstructors().stream()
        .flatMap(it -> it.getConstructorCallsFromSelf().stream())
        .anyMatch(it -> it.getTargetOwner().isAssignableTo(Throwable.class));
  }

  /** QueryChat, or QueryChatUseCase, is implemented by QueryChatHandler. */
  @Test
  void handlersAreNamedAfterTheirUseCase() {
    classes()
        .that(
            describe("implement a use case", it -> !it.isInterface() && !useCasesOf(it).isEmpty()))
        .should(
            comply(
                "have the name of its use case, with Handler instead of UseCase",
                it ->
                    useCasesOf(it).stream()
                        .allMatch(useCase -> it.getSimpleName().equals(handlerOf(useCase)))))
        .because("the use case then leads to its code, and a class handles only one")
        .check(CLASSES);
  }

  /** Without the annotation, the rule above does not see a use case. */
  @Test
  void everyUseCaseIsAnnotated() {
    classes()
        .that()
        .resideInAPackage(ROOT + "*.application.port.in..")
        .and()
        .areInterfaces()
        .and()
        .areTopLevelClasses()
        .and()
        .haveSimpleNameNotEndingWith("Failure")
        .and()
        .doNotHaveSimpleName("package-info") // compiled to an interface
        .should()
        .beAnnotatedWith(UseCase.class)
        .check(CLASSES);
  }

  private static List<JavaClass> useCasesOf(JavaClass type) {
    return type.getAllRawInterfaces().stream()
        .filter(it -> it.isAnnotatedWith(UseCase.class))
        .toList();
  }

  private static String handlerOf(JavaClass useCase) {
    return useCase.getSimpleName().replaceFirst("UseCase$", "") + "Handler";
  }

  @ParameterizedTest
  @ValueSource(strings = {"messaging", "canvas", "assets", "auth", "worker"})
  void changesComeInAsCommands(String name) {
    methods()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ROOT + name + ".application.service..")
        .and(describe("change something for a use case", LayerRulesTests::changesSomething))
        .should(
            new ArchCondition<>("handle the one command that their use case is named after") {
              @Override
              public void check(JavaMethod method, ConditionEvents events) {
                var types = method.getRawParameterTypes();
                if (types.size() != 1
                    || !isCommand(types.getFirst())
                    || !nameOf(method)
                        .equals(types.getFirst().getSimpleName() + "Handler.handle")) {
                  events.add(
                      SimpleConditionEvent.violated(
                          method, nameOf(method) + " does not handle the command of its name"));
                }
              }
            })
        .check(CLASSES);

    var commands =
        CLASSES.stream()
            .filter(it -> it.getPackageName().startsWith(ROOT + name + ".application.service"))
            .flatMap(it -> it.getMethods().stream())
            .filter(LayerRulesTests::changesSomething)
            .map(it -> it.getRawParameterTypes().getFirst())
            .filter(LayerRulesTests::hasRawInput)
            .filter(it -> !NOTHING_IS_REQUIRED.containsKey(it.getSimpleName()))
            .toList();
    assertThat(commands)
        .isNotEmpty()
        .allSatisfy(it -> {
          assertThat(has(it, "validateThenCreate")).as("validates: " + it.getName()).isTrue();
          assertThat(refusesValues(it)).as("refuses in its constructor: " + it.getName()).isTrue();
          assertThat(it.getConstructors())
              .flatMap(JavaCodeUnit::getAccessesToSelf)
              .as("only makes itself: " + it.getName())
              .allMatch(access -> access.getOriginOwner().equals(it));
        });
  }

  /** Commands with raw input that may all be missing, and why. */
  private static final Map<String, String> NOTHING_IS_REQUIRED =
      Map.of(
          "StartLogin",
          "a new browser has no cookie, and without a path people go to the home page",
          "Logout",
          "it also succeeds without a session",
          "IndexMessage",
          "a message with only files has no text",
          "IndexEditedMessage",
          "a message with only files has no text");

  @Test
  void everyListedCommandStillRequiresNothing() {
    var withoutValidation =
        CLASSES.stream()
            .filter(LayerRulesTests::isCommand)
            .filter(it -> hasRawInput(it) && !has(it, "validateThenCreate"))
            .map(JavaClass::getSimpleName);
    assertThat(withoutValidation).containsAll(NOTHING_IS_REQUIRED.keySet());
  }

  /** They pass on what a command or the domain refuses. */
  @ParameterizedTest
  @ValueSource(strings = {"messaging", "canvas", "assets", "auth", "worker"})
  void handlersDoNotValidate(String name) {
    noClasses()
        .that()
        .resideInAPackage(ROOT + name + ".application.service..")
        .should()
        .callConstructorWhere(
            describe(
                "it makes an error about invalid input",
                call ->
                    call.getTargetOwner().getAllRawInterfaces().stream()
                        .anyMatch(it -> it.getSimpleName().equals("InvalidInput"))))
        .check(CLASSES);
  }

  /** Change something without a command, because nobody asks for it: a job cleans up. */
  private static final List<String> JOBS =
      List.of(
          "RetainAssetsHandler",
          "CleanUpScansHandler",
          "RetainCanvasHandler",
          "CleanUpExportsHandler",
          "RetainWorkspacesHandler",
          "PurgeMessagesHandler",
          "MakeNextThumbnailHandler",
          "RunRetentionHandler");

  /** Only change what may be lost, and why that needs no command. */
  private static final Map<String, String> ONLY_PASSING =
      Map.of(
          "CheckChannelAccessHandler",
          "it remembers in a cache who may read what",
          "ResolveAccessHandler",
          "it remembers in a cache who may read what",
          "TrackPresenceHandler",
          "who is there or typing is forgotten within a minute");

  /** Also when a class that it calls has the transaction, such as AssetTransitions. */
  private static boolean changesSomething(JavaMethod method) {
    return isUseCase(method)
        && !JOBS.contains(method.getOwner().getSimpleName())
        && !ONLY_PASSING.containsKey(method.getOwner().getSimpleName())
        && (isNamedAsAChange(method) || leadsToAChange(method));
  }

  private static boolean isNamedAsAChange(JavaMethod method) {
    return useCasesOf(method.getOwner()).stream()
        .anyMatch(it -> it.getSimpleName().endsWith("UseCase"));
  }

  private static boolean leadsToAChange(JavaMethod useCase) {
    var seen = new HashSet<JavaCodeUnit>();
    var open = new ArrayDeque<JavaCodeUnit>(List.of(useCase));
    while (!open.isEmpty()) {
      var method = open.pop();
      if (!seen.add(method)) {
        continue;
      }
      if (writes(method)) {
        return true;
      }
      Stream.concat(
              method.getMethodCallsFromSelf().stream(),
              method.getMethodReferencesFromSelf().stream())
          .map(it -> it.getTarget())
          .filter(it -> it.getOwner().getPackageName().equals(useCase.getOwner().getPackageName()))
          .forEach(it -> it.resolveMember().ifPresent(open::add));
    }
    return false;
  }

  private static boolean writes(JavaCodeUnit method) {
    return method
            .tryGetAnnotationOfType(UseCaseTransaction.class)
            .filter(it -> !it.readOnly())
            .isPresent()
        || method.getMethodCallsFromSelf().stream().anyMatch(LayerRulesTests::isSaved);
  }

  /**
   * Not everything needs a transaction: sessions are in Redis, and the worker sends its results to
   * Kafka. What a port or a repository returns nothing for, it does for its effect.
   */
  private static boolean isSaved(JavaMethodCall call) {
    var owner = call.getTargetOwner();
    var isPort = owner.getPackageName().contains(".application.port.out");
    var isRepository = owner.getPackageName().endsWith(".domain.repository");
    return isRepository
            && (call.getName().startsWith("save") || call.getName().startsWith("delete"))
        || (isPort || isRepository)
            && call.getTarget().getRawReturnType().isEquivalentTo(void.class)
            && !owner.getSimpleName().endsWith("Metrics");
  }

  @Test
  void everyListedHandlerStillChangesSomething() {
    assertThat(Stream.concat(JOBS.stream(), ONLY_PASSING.keySet().stream()))
        .allSatisfy(job ->
            assertThat(
                    CLASSES.stream()
                        .filter(it -> it.getSimpleName().equals(job))
                        .flatMap(it -> it.getMethods().stream()))
                .anyMatch(LayerRulesTests::leadsToAChange));
  }

  private static boolean isCommand(JavaClass type) {
    return type.isRecord() && type.getPackageName().contains(".application.port.in");
  }

  private static boolean hasRawInput(JavaClass command) {
    return command.getFields().stream()
        .filter(it -> !it.getModifiers().contains(JavaModifier.STATIC))
        .map(it -> it.getRawType())
        .anyMatch(it -> it.isEquivalentTo(String.class) || it.isAssignableTo(Collection.class));
  }

  /** Use cases that may ignore a refusal, and why. */
  private static final Map<String, String> MAY_IGNORE_A_REFUSAL =
      Map.of(
          "RetainAssetsHandler.expireStaleUploads",
          "the upload was completed in the meantime",
          "CleanUpScansHandler.failStuckScans",
          "the result of the scan came in the meantime",
          "LocateFilesHandler.ownedBy",
          "a file without a thumbnail is a normal answer",
          "LocateFilesHandler.readableBy",
          "a file without a thumbnail is a normal answer");

  @Test
  void useCasesReturnFailuresOnlyInAnEither() {
    methods()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ROOT + "*.application.port.in..")
        .should(returnFailuresOnlyInAnEither())
        .andShould(declareNoExceptions())
        .because("the signature has to show that a use case can be refused")
        .check(CLASSES);
  }

  /** Something that a use case calls can say no, but its own signature does not show that. */
  @Test
  void useCasesWithoutEitherHideNoRefusal() {
    methods()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ROOT + "*.application.service..")
        .and()
        .doNotHaveRawReturnType(Either.class)
        .should(hideNoRefusal())
        .because("a use case that can be refused returns Either")
        .check(CLASSES);
  }

  @Test
  void everyListedUseCaseStillIgnoresARefusal() {
    var ignoring =
        CLASSES.stream()
            .flatMap(it -> it.getMethods().stream())
            .filter(it -> it.getOwner().getPackageName().contains(".application.service"))
            .filter(it -> !it.getRawReturnType().isEquivalentTo(Either.class))
            .filter(it -> isUseCase(it) && !refusableCalls(it).isEmpty())
            .map(LayerRulesTests::nameOf)
            .toList();

    assertThat(ignoring).containsAll(MAY_IGNORE_A_REFUSAL.keySet());
  }

  private static String nameOf(JavaMethod method) {
    return method.getOwner().getSimpleName() + "." + method.getName();
  }

  private static ArchCondition<JavaMethod> returnFailuresOnlyInAnEither() {
    return new ArchCondition<>("return failures only in an Either") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        var hasFailure =
            method.getReturnType().getAllInvolvedRawTypes().stream()
                .anyMatch(LayerRulesTests::isFailure);
        if (hasFailure && !method.getRawReturnType().isEquivalentTo(Either.class)) {
          events.add(
              SimpleConditionEvent.violated(
                  method, method.getFullName() + " returns a failure without an Either"));
        }
      }
    };
  }

  /** {@code notDeclareThrowableOfType} does not see subclasses. */
  private static ArchCondition<JavaMethod> declareNoExceptions() {
    return new ArchCondition<>("declare no exceptions") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        if (!method.getExceptionTypes().isEmpty()) {
          events.add(
              SimpleConditionEvent.violated(
                  method, method.getFullName() + " declares an exception"));
        }
      }
    };
  }

  private static boolean isFailure(JavaClass type) {
    return type.getPackageName().contains(".application.port.in")
        && Stream.concat(Stream.of(type), type.getAllRawInterfaces().stream())
            .anyMatch(it -> it.getSimpleName().endsWith("Failure"));
  }

  private static ArchCondition<JavaMethod> hideNoRefusal() {
    return new ArchCondition<>("not call anything that can be refused") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        var name = nameOf(method);
        if (!isUseCase(method) || MAY_IGNORE_A_REFUSAL.containsKey(name)) {
          return;
        }
        refusableCalls(method)
            .forEach(it ->
                events.add(
                    SimpleConditionEvent.violated(
                        method, name + " hides a refusal: " + it.getDescription())));
      }
    };
  }

  private static boolean isUseCase(JavaMethod method) {
    return method.getOwner().getAllRawInterfaces().stream()
        .filter(it -> it.getPackageName().contains(".application.port.in"))
        .anyMatch(it ->
            it.tryGetMethod(
                    method.getName(),
                    method.getRawParameterTypes().stream()
                        .map(JavaClass::getName)
                        .toArray(String[]::new))
                .isPresent());
  }

  /** Also those in other methods of the same class that the use case leads to. */
  private static List<JavaAccess<?>> refusableCalls(JavaMethod useCase) {
    var found = new ArrayList<JavaAccess<?>>();
    var seen = new HashSet<JavaCodeUnit>();
    var open = new ArrayDeque<JavaCodeUnit>(List.of(useCase));
    while (!open.isEmpty()) {
      var unit = open.pop();
      if (!seen.add(unit)) {
        continue;
      }
      Stream.concat(
              unit.getMethodCallsFromSelf().stream(), unit.getMethodReferencesFromSelf().stream())
          .forEach(call -> {
            var target = call.getTarget();
            if (!target.getOwner().getPackageName().startsWith("com.schippernaasttilde.")) {
              return;
            }
            if (target.getRawReturnType().isEquivalentTo(Either.class)
                || target.getRawReturnType().isEquivalentTo(Validation.class)) {
              found.add(call);
            } else if (target.getOwner().equals(useCase.getOwner())) {
              target.resolveMember().ifPresent(open::add);
            }
          });
    }
    return found;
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
