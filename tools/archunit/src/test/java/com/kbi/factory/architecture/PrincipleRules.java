package com.kbi.factory.architecture;

import com.tngtech.archunit.base.HasDescription;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.properties.CanBeAnnotated;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.util.List;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * Code implementation principles that can be checked on bytecode. Each violation message starts
 * with the rule ID that config/principles/registry.json maps to its principle. Annotations are
 * matched by name, so the rules work without Spring or Jakarta on the verifier's classpath.
 *
 * <p>These rules check one concrete, documented practice per principle. They do not establish the
 * whole principle; see the registry for what each rule leaves unverified.
 */
final class PrincipleRules {
    static final String EXPLICIT_DEPENDENCIES = "CODE-EXPLICIT-DEPENDENCIES";
    static final String ENCAPSULATION = "CODE-ENCAPSULATION";
    static final String CONSISTENT_ERROR_HANDLING = "CODE-CONSISTENT-ERROR-HANDLING";
    static final String BOUNDED_QUERIES = "CODE-BOUNDED-QUERIES";
    static final String NO_PROFILES = "CODE-NO-PROFILES";
    static final String STATELESS = "CODE-STATELESS";
    static final String COMPOSITION = "CODE-COMPOSITION";

    /** HTTP session state: the session itself and Spring's session-scope annotations (DEC-013 K30 Q2). */
    private static final Set<String> SESSION = Set.of(
            "jakarta.servlet.http.HttpSession", "javax.servlet.http.HttpSession",
            "org.springframework.web.context.annotation.SessionScope",
            "org.springframework.web.bind.annotation.SessionAttributes",
            "org.springframework.web.bind.annotation.SessionAttribute");

    /** Spring Data query results that can grow without bound (DEC-013 K11 Q11). */
    private static final Set<String> COLLECTIONS = Set.of("java.util.List", "java.util.Collection", "java.util.Set",
            "java.lang.Iterable", "java.util.stream.Stream");
    /** Parameters that bound a Spring Data query. */
    private static final Set<String> BOUNDS = Set.of("org.springframework.data.domain.Pageable",
            "org.springframework.data.domain.Limit", "org.springframework.data.domain.ScrollPosition");
    /** Derived queries whose name limits the result: findFirst..., findTop10... */
    private static final java.util.regex.Pattern BOUNDED_NAME =
            java.util.regex.Pattern.compile("^(find|read|get|query|search|stream)(First|Top)[0-9]*.*");
    private static final String PROFILE = "org.springframework.context.annotation.Profile";


    /** Constructor injection instead of field or method injection (code implementation principles). */
    private static final Set<String> INJECTION = Set.of(
            "org.springframework.beans.factory.annotation.Autowired",
            "org.springframework.beans.factory.annotation.Value",
            "jakarta.inject.Inject", "javax.inject.Inject",
            "jakarta.annotation.Resource", "javax.annotation.Resource");
    private static final Set<String> ADVICE = Set.of(
            "org.springframework.web.bind.annotation.RestControllerAdvice",
            "org.springframework.web.bind.annotation.ControllerAdvice");
    private static final String EXCEPTION_HANDLER = "org.springframework.web.bind.annotation.ExceptionHandler";

    private PrincipleRules() { }

    static EvaluationResult evaluate(JavaClasses imported, List<String> basePackages) {
        var production = imported.that(new com.tngtech.archunit.base.DescribedPredicate<JavaClass>("production class") {
            @Override
            public boolean test(JavaClass type) {
                return HexagonalRules.owner(type.getPackageName(), basePackages) != null;
            }
        });
        return classes().should(new ArchCondition<JavaClass>("follow code implementation principles") {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                checkExplicitDependencies(type, events);
                checkEncapsulation(type, events);
                checkErrorHandling(type, basePackages, events);
                checkQueries(type, events);
                checkProfiles(type, events);
                checkStateless(type, events);
                checkComposition(type, basePackages, events);
            }
        }).allowEmptyShould(true).evaluate(production);
    }

    /**
     * Every Spring Data query that returns a collection is bounded by a Pageable, Limit or ScrollPosition
     * parameter or by a First/Top name, and nothing calls an unbounded findAll (DEC-013 K11 Q11).
     */
    private static void checkQueries(JavaClass type, ConditionEvents events) {
        if (type.isInterface() && springDataRepository(type)) {
            for (var method : type.getMethods()) {
                if (COLLECTIONS.contains(method.getRawReturnType().getName()) && !BOUNDED_NAME.matcher(method.getName()).matches()
                        && method.getRawParameterTypes().stream().noneMatch(p -> BOUNDS.contains(p.getName()))) {
                    violation(events, type, BOUNDED_QUERIES, "Collection queries take a Pageable, Limit or ScrollPosition: "
                            + method.getFullName());
                }
            }
        }
        for (var call : type.getMethodCallsFromSelf()) {
            var owner = call.getTargetOwner();
            if (call.getName().equals("findAll") && (springDataRepository(owner)
                    || within(owner.getPackageName(), "org.springframework.data"))
                    && call.getTarget().getRawParameterTypes().stream().noneMatch(p -> BOUNDS.contains(p.getName()))) {
                violation(events, type, BOUNDED_QUERIES, "Unbounded findAll; pass a Pageable or Limit: " + call.getDescription());
            }
        }
    }

    private static boolean springDataRepository(JavaClass type) {
        return type.getAllRawInterfaces().stream().anyMatch(i -> within(i.getPackageName(), "org.springframework.data"));
    }

    /** Production code has no profile-specific beans; environments differ only in configuration (DEC-013 K11 Q13c). */
    private static void checkProfiles(JavaClass type, ConditionEvents events) {
        if (type.isAnnotatedWith(PROFILE) || type.getMembers().stream().anyMatch(m -> m.isAnnotatedWith(PROFILE))) {
            violation(events, type, NO_PROFILES, "Profile-specific beans are not allowed; configure environments through "
                    + "properties: " + type.getName());
        }
    }

    /** Production code keeps no HTTP session state; any instance serves any request (DEC-013 K30 Q2). */
    private static void checkStateless(JavaClass type, ConditionEvents events) {
        type.getDirectDependenciesFromSelf().stream()
                .map(dependency -> dependency.getTargetClass().getName())
                .filter(SESSION::contains)
                .distinct()
                .forEach(target -> violation(events, type, STATELESS, "HTTP session state (" + target
                        + "); keep state in the database: " + type.getName()));
    }

    /**
     * A class extends another class of its own service only when both are exceptions; framework and
     * JDK base classes stay allowed (DEC-013 K30 Q3).
     */
    private static void checkComposition(JavaClass type, List<String> basePackages, ConditionEvents events) {
        var parent = type.getRawSuperclass();
        if (parent.isEmpty()) {
            return;
        }
        String service = HexagonalRules.owner(type.getPackageName(), basePackages);
        String parentService = HexagonalRules.owner(parent.get().getPackageName(), basePackages);
        if (service != null && service.equals(parentService) && !type.isAssignableTo(Throwable.class)) {
            violation(events, type, COMPOSITION, "Inheritance between service classes; compose instead: "
                    + type.getName() + " extends " + parent.get().getName());
        }
    }

    private static void checkExplicitDependencies(JavaClass type, ConditionEvents events) {
        for (JavaField field : type.getFields()) {
            if (annotatedWithAny(field, INJECTION)) {
                violation(events, type, EXPLICIT_DEPENDENCIES, "Field injection; inject through the constructor: "
                        + field.getFullName());
            }
        }
        for (var method : type.getMethods()) {
            if (annotatedWithAny(method, INJECTION)) {
                violation(events, type, EXPLICIT_DEPENDENCIES, "Method injection; inject through the constructor: "
                        + method.getFullName());
            }
        }
    }

    private static void checkEncapsulation(JavaClass type, ConditionEvents events) {
        for (JavaField field : type.getFields()) {
            var modifiers = field.getModifiers();
            if (modifiers.contains(JavaModifier.PUBLIC) && !modifiers.contains(JavaModifier.FINAL)
                    && !modifiers.contains(JavaModifier.SYNTHETIC)) {
                violation(events, type, ENCAPSULATION, "Public mutable field exposes state: " + field.getFullName());
            }
        }
    }

    private static void checkErrorHandling(JavaClass type, List<String> basePackages, ConditionEvents events) {
        boolean advice = annotatedWithAny(type, ADVICE);
        boolean handlesExceptions = type.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(EXCEPTION_HANDLER));
        if (handlesExceptions && !advice) {
            violation(events, type, CONSISTENT_ERROR_HANDLING,
                    "@ExceptionHandler outside a @RestControllerAdvice: " + type.getName());
        }
        if (advice) {
            String base = HexagonalRules.owner(type.getPackageName(), basePackages);
            String role = base == null ? null : HexagonalRules.role(type.getPackageName(), base);
            if (role == null || !role.equals("adapter.in")) {
                violation(events, type, CONSISTENT_ERROR_HANDLING,
                        "Error serialization belongs in an inbound adapter (adapter.in): " + type.getName());
            }
        }
    }

    private static boolean annotatedWithAny(CanBeAnnotated element, Set<String> annotations) {
        return annotations.stream().anyMatch(element::isAnnotatedWith);
    }

    private static boolean within(String name, String prefix) {
        return name.equals(prefix) || name.startsWith(prefix + ".");
    }

    private static void violation(ConditionEvents events, HasDescription origin, String rule, String message) {
        events.add(SimpleConditionEvent.violated(origin, "[" + rule + "] " + message));
    }
}
