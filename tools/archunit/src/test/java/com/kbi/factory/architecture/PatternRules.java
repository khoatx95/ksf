package com.kbi.factory.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaEnumConstant;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * Structural rules for engineering patterns adopted in knowledge/decisions/DEC-005. Each violation
 * message starts with the rule ID that config/patterns/registry.json maps to its patterns.
 * Annotations are matched by name, so the rules work without Spring on the verifier's classpath.
 *
 * <p>These rules check the structural part of a pattern only; behavior needs the service's tests.
 */
final class PatternRules {
    static final String PERSISTENCE_ADAPTER = "PATTERN-PERSISTENCE-ADAPTER";
    static final String PORT_IMPLEMENTATIONS = "PATTERN-PORT-IMPLEMENTATIONS";
    static final String STATELESS_SINGLETON = "PATTERN-STATELESS-SINGLETON";
    static final String LOCK_TIMEOUT = "PATTERN-LOCK-TIMEOUT";

    private static final String LOCK = "org.springframework.data.jpa.repository.Lock";
    private static final String QUERY_HINTS = "org.springframework.data.jpa.repository.QueryHints";
    private static final Set<String> LOCK_TIMEOUT_HINTS = Set.of("jakarta.persistence.lock.timeout",
            "javax.persistence.lock.timeout");

    /**
     * Persistence namespaces (exact package and descendants): outbound persistence adapter and bootstrap only
     * (DEC-005 Q1; ComponentRules narrows adapter.out to its persistence group, DEC-006 Q1).
     */
    static final List<String> PERSISTENCE = List.of(
            "jakarta.persistence", "javax.persistence", "org.hibernate", "java.sql", "javax.sql",
            "org.springframework.jdbc", "org.springframework.orm",
            "org.springframework.data.repository", "org.springframework.data.jpa", "org.springframework.data.jdbc",
            "org.springframework.data.r2dbc", "org.springframework.data.mongodb", "org.springframework.data.redis",
            "org.springframework.data.cassandra", "org.springframework.data.elasticsearch",
            "org.springframework.data.neo4j");
    /** Bean Validation, not persistence. */
    private static final List<String> PERSISTENCE_EXEMPT = List.of("org.hibernate.validator");

    static boolean isPersistence(String packageName) {
        return PERSISTENCE.stream().anyMatch(p -> within(packageName, p))
                && PERSISTENCE_EXEMPT.stream().noneMatch(p -> within(packageName, p));
    }

    static final Set<String> SINGLETON_STEREOTYPES = Set.of(
            "org.springframework.stereotype.Component", "org.springframework.stereotype.Service",
            "org.springframework.stereotype.Repository", "org.springframework.stereotype.Controller",
            "org.springframework.web.bind.annotation.RestController",
            "org.springframework.web.bind.annotation.ControllerAdvice",
            "org.springframework.web.bind.annotation.RestControllerAdvice",
            "org.springframework.context.annotation.Configuration");
    private static final Set<String> STATEFUL_EXEMPT = Set.of(
            "org.springframework.context.annotation.Scope",
            "org.springframework.web.context.annotation.RequestScope",
            "org.springframework.web.context.annotation.SessionScope",
            "org.springframework.boot.context.properties.ConfigurationProperties");

    private PatternRules() { }

    static EvaluationResult evaluate(JavaClasses imported, List<String> basePackages) {
        var production = imported.that(new DescribedPredicate<JavaClass>("production class") {
            @Override
            public boolean test(JavaClass type) {
                return HexagonalRules.owner(type.getPackageName(), basePackages) != null;
            }
        });
        return classes().should(new ArchCondition<JavaClass>("follow the adopted pattern rules") {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                String base = HexagonalRules.owner(type.getPackageName(), basePackages);
                String role = HexagonalRules.role(type.getPackageName(), base);
                checkPersistence(type, role, events);
                checkPortImplementation(type, base, role, production, basePackages, events);
                checkStatelessSingleton(type, events);
                checkLockTimeout(type, events);
            }
        }).allowEmptyShould(true).evaluate(production);
    }

    // The core already rejects persistence types (ARCH-CORE-INDEPENDENCE); this adds inbound adapters.
    private static void checkPersistence(JavaClass type, String role, ConditionEvents events) {
        if (role == null || !role.equals("adapter.in")) {
            return;
        }
        for (var dependency : type.getDirectDependenciesFromSelf()) {
            if (isPersistence(dependency.getTargetClass().getPackageName())) {
                violation(events, type, PERSISTENCE_ADAPTER, "Persistence belongs in an outbound adapter "
                        + "(adapter.out); inbound adapters call use cases: " + dependency.getDescription());
            }
        }
    }

    private static void checkPortImplementation(JavaClass port, String base, String role, JavaClasses production,
                                                List<String> basePackages, ConditionEvents events) {
        if (role == null || !role.startsWith("application.port.") || !port.isInterface() || port.isAnnotation()
                || port.getSimpleName().equals("package-info")) {
            return;
        }
        String owner = role.equals("application.port.in") ? "application.service" : "adapter.out";
        boolean implemented = production.stream().anyMatch(candidate ->
                !candidate.isInterface() && !candidate.getModifiers().contains(JavaModifier.ABSTRACT)
                        && base.equals(HexagonalRules.owner(candidate.getPackageName(), basePackages))
                        && owner.equals(HexagonalRules.role(candidate.getPackageName(), base))
                        && candidate.isAssignableTo(port.getName()));
        if (!implemented) {
            violation(events, port, PORT_IMPLEMENTATIONS, "Port without a concrete implementation in "
                    + owner + ": " + port.getName());
        }
    }

    private static void checkStatelessSingleton(JavaClass type, ConditionEvents events) {
        if (SINGLETON_STEREOTYPES.stream().noneMatch(type::isAnnotatedWith)
                || STATEFUL_EXEMPT.stream().anyMatch(type::isAnnotatedWith)) {
            return;
        }
        for (JavaField field : type.getFields()) {
            var modifiers = field.getModifiers();
            if (!modifiers.contains(JavaModifier.STATIC) && !modifiers.contains(JavaModifier.FINAL)
                    && !modifiers.contains(JavaModifier.SYNTHETIC)) {
                violation(events, type, STATELESS_SINGLETON, "Mutable field in a singleton bean is shared "
                        + "across requests; make it final or move the state: " + field.getFullName());
            }
        }
    }

    /**
     * Every pessimistic lock declares a lock timeout, so a held lock cannot block callers indefinitely
     * (Pessimistic Locking, DEC-013 K11 Q14): {@code @Lock(PESSIMISTIC_*)} with a
     * {@code jakarta.persistence.lock.timeout} query hint.
     */
    private static void checkLockTimeout(JavaClass type, ConditionEvents events) {
        for (JavaMethod method : type.getMethods()) {
            boolean pessimistic = method.getAnnotations().stream()
                    .filter(a -> a.getRawType().getName().equals(LOCK))
                    .flatMap(a -> a.tryGetExplicitlyDeclaredProperty("value").stream())
                    .anyMatch(v -> v instanceof JavaEnumConstant c && c.name().startsWith("PESSIMISTIC"));
            if (pessimistic && !hasLockTimeoutHint(method)) {
                violation(events, type, LOCK_TIMEOUT, "Pessimistic lock without a lock timeout; add "
                        + "@QueryHints(@QueryHint(name = \"jakarta.persistence.lock.timeout\", value = ...)): "
                        + method.getFullName());
            }
        }
    }

    private static boolean hasLockTimeoutHint(JavaMethod method) {
        return method.getAnnotations().stream()
                .filter(a -> a.getRawType().getName().equals(QUERY_HINTS))
                .flatMap(a -> a.tryGetExplicitlyDeclaredProperty("value").stream())
                .filter(JavaAnnotation[].class::isInstance)
                .flatMap(hints -> Arrays.stream((JavaAnnotation<?>[]) hints))
                .anyMatch(hint -> hint.tryGetExplicitlyDeclaredProperty("name")
                        .filter(name -> LOCK_TIMEOUT_HINTS.contains(name.toString())).isPresent());
    }

    private static boolean within(String name, String prefix) {
        return name.equals(prefix) || name.startsWith(prefix + ".");
    }

    private static void violation(ConditionEvents events, JavaClass type, String rule, String message) {
        events.add(SimpleConditionEvent.violated(type, "[" + rule + "] " + message));
    }
}
