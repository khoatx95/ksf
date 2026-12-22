package com.kbi.factory.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaEnumConstant;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.properties.CanBeAnnotated;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spring component rules from the architecture test catalog, adopted in
 * knowledge/decisions/DEC-006: placement, naming, wiring and transaction boundaries; and the
 * approved places of security libraries (knowledge/decisions/DEC-008 Q5). Each violation message
 * starts with the rule ID that config/architecture/tests.json maps to the catalog rule IDs.
 * Annotations and types are matched by name, so the verifier needs no Spring on its classpath;
 * application-defined meta-annotations are not recognized.
 *
 * <p>The core (domain and application) already rejects every Spring, persistence and transport type
 * (ARCH-CORE-INDEPENDENCE). Rules about Spring components therefore check adapters and bootstrap,
 * so a violation in the core is reported once.
 */
final class ComponentRules {
  static final String PLACEMENT = "ARCH-COMPONENT-PLACEMENT";
  static final String NAMING = "ARCH-NAMING";
  static final String WIRING = "ARCH-WIRING";
  static final String TRANSACTIONS = "ARCH-TRANSACTIONS";
  static final String SECURITY = "ARCH-SECURITY-COMPONENTS";
  static final String NO_CATCH_ALL = "ARCH-NO-CATCH-ALL";

  /**
   * Package names that collect unrelated code and hide its owner (DEC-013 K33 Q2, ARCH-MOD-005).
   */
  private static final Set<String> CATCH_ALL =
      Set.of("common", "shared", "util", "utils", "helper", "helpers", "misc");

  private static final Set<String> CONTROLLERS =
      Set.of(
          "org.springframework.stereotype.Controller",
          "org.springframework.web.bind.annotation.RestController");
  private static final Set<String> ENTITY =
      Set.of("jakarta.persistence.Entity", "javax.persistence.Entity");
  private static final Set<String> LISTENERS =
      Set.of(
          "org.springframework.kafka.annotation.KafkaListener",
          "org.springframework.kafka.annotation.KafkaHandler",
          "org.springframework.amqp.rabbit.annotation.RabbitListener",
          "org.springframework.amqp.rabbit.annotation.RabbitHandler",
          "org.springframework.jms.annotation.JmsListener");
  private static final Set<String> PRODUCERS =
      Set.of(
          "org.springframework.kafka.core.KafkaTemplate",
              "org.apache.kafka.clients.producer.Producer",
          "org.apache.kafka.clients.producer.KafkaProducer",
              "org.springframework.amqp.rabbit.core.RabbitTemplate",
          "org.springframework.jms.core.JmsTemplate",
              "org.springframework.cloud.stream.function.StreamBridge");
  private static final String CONFIGURATION =
      "org.springframework.context.annotation.Configuration";
  private static final String SPRING_BOOT_APPLICATION =
      "org.springframework.boot.autoconfigure.SpringBootApplication";
  private static final Set<String> CONFIGURATIONS =
      Set.of(
          CONFIGURATION,
          SPRING_BOOT_APPLICATION,
          "org.springframework.security.config.annotation.web.configuration.EnableWebSecurity",
          "org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity");
  private static final String BEAN = "org.springframework.context.annotation.Bean";
  private static final String MAPPER = "org.mapstruct.Mapper";
  private static final Set<String> SERVICE_LOCATORS =
      Set.of(
          "org.springframework.context.ApplicationContext",
          "org.springframework.context.ConfigurableApplicationContext",
          "org.springframework.context.ApplicationContextAware",
          "org.springframework.beans.factory.BeanFactory",
          "org.springframework.beans.factory.ListableBeanFactory",
          "org.springframework.beans.factory.config.AutowireCapableBeanFactory",
          "org.springframework.beans.factory.BeanFactoryAware");
  private static final Set<String> TRANSACTIONAL =
      Set.of(
          "org.springframework.transaction.annotation.Transactional",
          "jakarta.transaction.Transactional",
          "javax.transaction.Transactional");
  private static final Set<String> TRANSACTION_TYPES =
      union(
          TRANSACTIONAL,
          Set.of(
              "org.springframework.transaction.support.TransactionTemplate",
              "org.springframework.transaction.reactive.TransactionalOperator",
              "org.springframework.transaction.PlatformTransactionManager",
              "org.springframework.transaction.ReactiveTransactionManager",
              "org.springframework.transaction.TransactionManager"));

  /**
   * Calls that change transaction propagation; only the default (REQUIRED) is approved (DEC-013 K11
   * Q5).
   */
  private static final Set<String> PROPAGATION_SETTERS =
      Set.of("setPropagationBehavior", "setPropagationBehaviorName");

  /** JWT processing (ARCH-SEC-03): bootstrap and adapter.in.web only. */
  private static final Set<String> JWT =
      Set.of(
          "org.springframework.security.oauth2.jwt",
          "com.nimbusds.jose",
          "com.nimbusds.jwt",
          "io.jsonwebtoken");

  /** Cryptography (ARCH-SEC-04): adapter.out only. */
  private static final Set<String> CRYPTOGRAPHY =
      Set.of("javax.crypto", "org.springframework.security.crypto.encrypt", "org.bouncycastle");

  /**
   * Password encoder implementations (ARCH-SEC-06): bootstrap only; the PasswordEncoder interface
   * is not one.
   */
  private static final Set<String> PASSWORD_ENCODERS =
      Set.of(
          "org.springframework.security.crypto.password",
          "org.springframework.security.crypto.bcrypt",
          "org.springframework.security.crypto.argon2",
          "org.springframework.security.crypto.scrypt",
          "org.springframework.security.crypto.factory");

  private static final String PASSWORD_ENCODER =
      "org.springframework.security.crypto.password.PasswordEncoder";

  /** Environment access (ARCH-SEC-05): bootstrap only. */
  private static final Set<String> ENVIRONMENT = Set.of("getenv", "getProperty");

  /** Security context changes (ARCH-SEC-08): bootstrap and inbound adapters only. */
  private static final Map<String, Set<String>> CONTEXT_CHANGES =
      Map.of(
          "org.springframework.security.core.context.SecurityContextHolder",
          Set.of(
              "setContext",
              "clearContext",
              "createEmptyContext",
              "setDeferredContext",
              "setContextHolderStrategy",
              "setStrategyName"),
          "org.springframework.security.core.context.SecurityContext",
          Set.of("setAuthentication"));

  private ComponentRules() {}

  static EvaluationResult evaluate(JavaClasses imported, List<String> basePackages) {
    var production =
        imported.that(
            new DescribedPredicate<JavaClass>("production class") {
              @Override
              public boolean test(JavaClass type) {
                return HexagonalRules.owner(type.getPackageName(), basePackages) != null;
              }
            });
    return classes()
        .should(
            new ArchCondition<JavaClass>("follow the Spring component rules") {
              @Override
              public void check(JavaClass type, ConditionEvents events) {
                checkCatchAll(type, basePackages, events);
                var location = Location.of(type, basePackages);
                if (location == null) {
                  return; // ARCH-SOURCE-STRUCTURE reports classes outside the responsibility
                          // packages
                }
                checkPlacement(type, location, basePackages, events);
                checkNaming(type, location, events);
                checkWiring(type, location, basePackages, events);
                checkTransactions(type, location, events);
                checkSecurity(type, location, events);
              }
            })
        .allowEmptyShould(true)
        .evaluate(production);
  }

  /**
   * A class's responsibility role and, for adapters, its group: adapter.in.web has role adapter.in,
   * group web.
   */
  private record Location(String base, String role, String group) {
    static Location of(JavaClass type, List<String> basePackages) {
      String base = HexagonalRules.owner(type.getPackageName(), basePackages);
      String role = base == null ? null : HexagonalRules.role(type.getPackageName(), base);
      if (role == null) {
        return null;
      }
      String prefix = base + "." + role + ".";
      String group =
          role.startsWith("adapter.") && type.getPackageName().startsWith(prefix)
              ? type.getPackageName().substring(prefix.length()).split("\\.")[0]
              : "";
      return new Location(base, role, group);
    }

    boolean is(String expectedRole, String expectedGroup) {
      return role.equals(expectedRole) && group.equals(expectedGroup);
    }

    boolean adapterOrBootstrap() {
      return role.startsWith("adapter.") || role.equals("bootstrap");
    }

    String describe() {
      return group.isEmpty() ? role : role + "." + group;
    }
  }

  private static void checkPlacement(
      JavaClass type, Location at, List<String> bases, ConditionEvents events) {
    if (at.adapterOrBootstrap()) {
      if (annotatedWithAny(type, CONTROLLERS) && !at.is("adapter.in", "web")) {
        violation(
            events, type, PLACEMENT, "Controllers belong in adapter.in.web, not " + at.describe());
      }
      if (hasListener(type) && !at.is("adapter.in", "messaging")) {
        violation(
            events,
            type,
            PLACEMENT,
            "Message listeners belong in adapter.in.messaging, not " + at.describe());
      }
      if ((annotatedWithAny(type, CONFIGURATIONS)
              || type.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(BEAN)))
          && !at.role().equals("bootstrap")) {
        violation(
            events,
            type,
            PLACEMENT,
            "Spring configuration and bean definitions belong in bootstrap, not " + at.describe());
      }
      boolean persistenceAllowed =
          at.is("adapter.out", "persistence") || at.role().equals("bootstrap");
      boolean producersAllowed = at.is("adapter.out", "messaging") || at.role().equals("bootstrap");
      for (var target : referencedTypes(type).entrySet()) {
        String name = target.getKey();
        String packageName = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "";
        // Inbound adapters already fail PATTERN-PERSISTENCE-ADAPTER.
        if (!persistenceAllowed
            && at.role().equals("adapter.out")
            && PatternRules.isPersistence(packageName)) {
          violation(
              events,
              type,
              PLACEMENT,
              "Persistence belongs in adapter.out.persistence, not "
                  + at.describe()
                  + ": "
                  + target.getValue());
        }
        if (!producersAllowed && PRODUCERS.contains(name)) {
          violation(
              events,
              type,
              PLACEMENT,
              "Message producers belong in adapter.out.messaging, not "
                  + at.describe()
                  + ": "
                  + target.getValue());
        }
      }
    }
    if (!type.isInterface() && !type.getModifiers().contains(JavaModifier.ABSTRACT)) {
      for (JavaClass port : type.getAllRawInterfaces()) {
        String portRole = portRole(port, bases);
        if (portRole == null
            || !at.base().equals(HexagonalRules.owner(port.getPackageName(), bases))) {
          continue;
        }
        boolean inbound = portRole.equals("application.port.in");
        String expected = inbound ? "application.service" : "adapter.out";
        if (!at.role().equals(expected)) {
          violation(
              events,
              type,
              PLACEMENT,
              (inbound ? "Inbound" : "Outbound")
                  + " port implementations "
                  + "belong in "
                  + expected
                  + ", not "
                  + at.describe()
                  + ": implements "
                  + port.getName());
        }
      }
    }
  }

  /**
   * No catch-all package anywhere below a service's base package: without shared modules, no shared
   * code can depend on business modules (DEC-013 K33 Q2, ARCH-MOD-005).
   */
  private static void checkCatchAll(JavaClass type, List<String> bases, ConditionEvents events) {
    String base = HexagonalRules.owner(type.getPackageName(), bases);
    if (base == null || type.getPackageName().length() <= base.length()) {
      return;
    }
    for (String segment : type.getPackageName().substring(base.length() + 1).split("\\.")) {
      if (CATCH_ALL.contains(segment)) {
        violation(
            events,
            type,
            NO_CATCH_ALL,
            "Catch-all package '"
                + segment
                + "' hides ownership; put the "
                + "code in the module that owns it: "
                + type.getName());
        return;
      }
    }
  }

  private static void checkNaming(JavaClass type, Location at, ConditionEvents events) {
    String name = type.getSimpleName();
    if (name.equals("package-info")) {
      return;
    }
    requireSuffix(
        events,
        type,
        annotatedWithAny(type, CONTROLLERS),
        "Controller",
        "ARCH-NAME-001 controller");
    requireSuffix(
        events,
        type,
        at.role().equals("application.port.in")
            && type.isInterface()
            && !type.isAnnotation()
            && type.getEnclosingClass().isEmpty(),
        "UseCase",
        "ARCH-NAME-002 use case");
    requireSuffix(
        events,
        type,
        type.isInterface()
            && type.getAllRawInterfaces().stream()
                .anyMatch(i -> within(i.getPackageName(), "org.springframework.data")),
        "Repository",
        "ARCH-NAME-003 Spring Data repository");
    requireSuffix(
        events, type, annotatedWithAny(type, ENTITY), "Entity", "ARCH-NAME-004 JPA entity");
    requireSuffix(events, type, hasListener(type), "Consumer", "ARCH-NAME-005 message consumer");
    requireSuffix(
        events,
        type,
        type.isAnnotatedWith(CONFIGURATION) && !type.isAnnotatedWith(SPRING_BOOT_APPLICATION),
        "Config",
        "ARCH-NAME-007 configuration class");
    requireSuffix(events, type, type.isAnnotatedWith(MAPPER), "Mapper", "ARCH-NAME-008 mapper");
  }

  private static void checkWiring(
      JavaClass type, Location at, List<String> bases, ConditionEvents events) {
    if (at.role().startsWith("adapter.")) {
      for (var target : referencedTypes(type).entrySet()) {
        if (SERVICE_LOCATORS.contains(target.getKey())) {
          violation(
              events,
              type,
              WIRING,
              "Service locator outside bootstrap; inject the dependency through "
                  + "the constructor: "
                  + target.getValue());
        }
      }
    }
    if (at.role().equals("bootstrap")) {
      return;
    }
    for (var call : type.getConstructorCallsFromSelf()) {
      JavaClass target = call.getTargetOwner();
      if (sameTopLevel(type, target)) {
        continue;
      }
      boolean managed =
          annotatedWithAny(target, PatternRules.SINGLETON_STEREOTYPES)
              || (!target.isInterface()
                  && target.getAllRawInterfaces().stream()
                      .anyMatch(i -> portRole(i, bases) != null));
      if (managed) {
        violation(
            events,
            type,
            WIRING,
            "Only bootstrap constructs managed components (port implementations "
                + "and Spring components); inject it instead: "
                + call.getDescription());
      }
    }
  }

  private static void checkTransactions(JavaClass type, Location at, ConditionEvents events) {
    if (at.role().startsWith("adapter.") && !at.is("adapter.out", "persistence")) {
      for (var target : referencedTypes(type).entrySet()) {
        if (TRANSACTION_TYPES.contains(target.getKey())) {
          violation(
              events,
              type,
              TRANSACTIONS,
              "Transactions belong in adapter.out.persistence or at the "
                  + "use-case boundary in bootstrap, not "
                  + at.describe()
                  + ": "
                  + target.getValue());
        }
      }
    }
    for (var call : type.getMethodCallsFromSelf()) {
      if (!call.getTargetOwner().equals(type)) {
        continue;
      }
      call.getTarget()
          .resolveMember()
          .filter(method -> annotatedWithAny(method, TRANSACTIONAL))
          .ifPresent(method ->
              violation(
                  events,
                  type,
                  TRANSACTIONS,
                  "Self-invocation bypasses the transactional proxy: " + call.getDescription()));
    }
    checkPropagation(type, events);
  }

  /**
   * Only the default propagation, REQUIRED, in production code; anything else needs a decision
   * (DEC-013 K11 Q5).
   */
  private static void checkPropagation(JavaClass type, ConditionEvents events) {
    var annotated = new ArrayList<com.tngtech.archunit.core.domain.properties.HasAnnotations<?>>();
    annotated.add(type);
    annotated.addAll(type.getMethods());
    for (var element : annotated) {
      for (var annotation : element.getAnnotations()) {
        String name = annotation.getRawType().getName();
        if (!TRANSACTIONAL.contains(name)) {
          continue;
        }
        String property = name.startsWith("org.springframework") ? "propagation" : "value";
        annotation
            .tryGetExplicitlyDeclaredProperty(property)
            .filter(value ->
                value instanceof JavaEnumConstant constant && !constant.name().equals("REQUIRED"))
            .ifPresent(value ->
                violation(
                    events,
                    type,
                    TRANSACTIONS,
                    "Only the default propagation "
                        + "(REQUIRED) is approved; "
                        + describe(element)
                        + " declares "
                        + ((JavaEnumConstant) value).name()));
      }
    }
    for (var call : type.getMethodCallsFromSelf()) {
      if (PROPAGATION_SETTERS.contains(call.getName())) {
        violation(
            events,
            type,
            TRANSACTIONS,
            "Only the default propagation (REQUIRED) is approved: " + call.getDescription());
      }
    }
  }

  private static String describe(Object element) {
    return element instanceof JavaClass javaClass
        ? javaClass.getName()
        : ((com.tngtech.archunit.core.domain.JavaMember) element).getFullName();
  }

  /**
   * Security libraries only in their approved places (DEC-008 Q5). Spring types in the core already
   * fail ARCH-CORE-INDEPENDENCE, so Spring namespaces are checked in adapters and bootstrap only.
   */
  private static void checkSecurity(JavaClass type, Location at, ConditionEvents events) {
    boolean bootstrap = at.role().equals("bootstrap");
    for (var target : referencedTypes(type).entrySet()) {
      String name = target.getKey();
      String packageName = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "";
      boolean reported = at.adapterOrBootstrap() || !within(packageName, "org.springframework");
      if (reported
          && inAny(packageName, JWT)
          && !bootstrap
          && !at.is("adapter.in", "web")) {
        violation(
            events,
            type,
            SECURITY,
            "JWT processing belongs in bootstrap or adapter.in.web, not "
                + at.describe()
                + ": "
                + target.getValue());
      }
      if (reported && inAny(packageName, CRYPTOGRAPHY) && !at.role().equals("adapter.out")) {
        violation(
            events,
            type,
            SECURITY,
            "Cryptography belongs in adapter.out, not " + at.describe() + ": " + target.getValue());
      }
      if (reported
          && inAny(packageName, PASSWORD_ENCODERS)
          && !name.equals(PASSWORD_ENCODER)
          && !bootstrap) {
        violation(
            events,
            type,
            SECURITY,
            "Password encoder implementations belong in bootstrap, not "
                + at.describe()
                + "; use the PasswordEncoder interface: "
                + target.getValue());
      }
    }
    for (var call : type.getMethodCallsFromSelf()) {
      String owner = call.getTargetOwner().getName();
      if (owner.equals("java.lang.System") && ENVIRONMENT.contains(call.getName()) && !bootstrap) {
        violation(
            events,
            type,
            SECURITY,
            "Environment access belongs in bootstrap; bind it to configuration "
                + "properties instead, not "
                + at.describe()
                + ": "
                + call.getDescription());
      }
      if (CONTEXT_CHANGES.getOrDefault(owner, Set.of()).contains(call.getName())
          && at.adapterOrBootstrap()
          && !bootstrap
          && !at.role().equals("adapter.in")) {
        violation(
            events,
            type,
            SECURITY,
            "Security context changes belong in bootstrap or adapter.in, not "
                + at.describe()
                + ": "
                + call.getDescription());
      }
    }
  }

  private static boolean inAny(String packageName, Set<String> prefixes) {
    return prefixes.stream().anyMatch(prefix -> within(packageName, prefix));
  }

  /**
   * Types a class refers to, once each, with the first description: its dependencies and the
   * annotations on the class and its members (named explicitly, so annotation use never depends on
   * how dependencies are derived).
   */
  private static Map<String, String> referencedTypes(JavaClass type) {
    var referenced = new LinkedHashMap<String, String>();
    for (var dependency : type.getDirectDependenciesFromSelf()) {
      referenced.putIfAbsent(dependency.getTargetClass().getName(), dependency.getDescription());
    }
    type.getAnnotations()
        .forEach(a ->
            referenced.putIfAbsent(
                a.getRawType().getName(),
                type.getName() + " is annotated with @" + a.getRawType().getSimpleName()));
    for (var member : type.getMembers()) {
      member
          .getAnnotations()
          .forEach(a ->
              referenced.putIfAbsent(
                  a.getRawType().getName(),
                  member.getFullName() + " is annotated with @" + a.getRawType().getSimpleName()));
    }
    return referenced;
  }

  private static boolean hasListener(JavaClass type) {
    return annotatedWithAny(type, LISTENERS)
        || type.getMethods().stream().anyMatch(m -> annotatedWithAny(m, LISTENERS));
  }

  private static String portRole(JavaClass type, List<String> bases) {
    String base = HexagonalRules.owner(type.getPackageName(), bases);
    String role = base == null ? null : HexagonalRules.role(type.getPackageName(), base);
    return role != null && role.startsWith("application.port.") && type.isInterface() ? role : null;
  }

  private static boolean sameTopLevel(JavaClass first, JavaClass second) {
    return topLevel(first).equals(topLevel(second));
  }

  private static String topLevel(JavaClass type) {
    int nested = type.getName().indexOf('$');
    return nested < 0 ? type.getName() : type.getName().substring(0, nested);
  }

  private static void requireSuffix(
      ConditionEvents events, JavaClass type, boolean applies, String suffix, String role) {
    if (applies && !type.getSimpleName().endsWith(suffix)) {
      violation(
          events,
          type,
          NAMING,
          "Name of the " + role + " must end with " + suffix + ": " + type.getName());
    }
  }

  private static boolean annotatedWithAny(CanBeAnnotated element, Set<String> annotations) {
    return annotations.stream().anyMatch(element::isAnnotatedWith);
  }

  private static boolean within(String name, String prefix) {
    return name.equals(prefix) || name.startsWith(prefix + ".");
  }

  private static Set<String> union(Set<String> first, Set<String> second) {
    var all = new LinkedHashSet<>(first);
    all.addAll(second);
    return Set.copyOf(all);
  }

  private static void violation(
      ConditionEvents events, JavaClass type, String rule, String message) {
    events.add(SimpleConditionEvent.violated(type, "[" + rule + "] " + message));
  }
}
