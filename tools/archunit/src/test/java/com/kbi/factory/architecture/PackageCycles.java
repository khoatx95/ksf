package com.kbi.factory.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * No dependency cycles between the packages of one service (DEC-003 Q1). Classes in the same
 * package may refer to each other. Each package of a service is a node; a class dependency on
 * another package of the same service is an edge. Every class with an edge inside a strongly
 * connected component of two or more packages is reported once per target package, so the
 * violation maps to a source file.
 */
final class PackageCycles {
    static final String NO_PACKAGE_CYCLES = "ARCH-NO-PACKAGE-CYCLES";

    private PackageCycles() { }

    static EvaluationResult evaluate(JavaClasses imported, List<String> basePackages) {
        var production = imported.that(new DescribedPredicate<JavaClass>("production class") {
            @Override
            public boolean test(JavaClass type) {
                return HexagonalRules.owner(type.getPackageName(), basePackages) != null;
            }
        });
        Map<String, Set<String>> graph = new TreeMap<>();
        for (JavaClass type : production) {
            graph.computeIfAbsent(type.getPackageName(), key -> new TreeSet<>())
                    .addAll(targets(type, basePackages));
        }
        Map<String, Set<String>> cycles = cycles(graph);
        return classes().should(new ArchCondition<JavaClass>("not take part in package dependency cycles") {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                Set<String> cycle = cycles.get(type.getPackageName());
                if (cycle == null) {
                    return;
                }
                for (String target : targets(type, basePackages)) {
                    if (cycle.contains(target)) {
                        events.add(SimpleConditionEvent.violated(type, "[" + NO_PACKAGE_CYCLES + "] Package cycle "
                                + cycle + ": " + type.getName() + " depends on package " + target));
                    }
                }
            }
        }).allowEmptyShould(true).evaluate(production);
    }

    /** Other packages of the same service that the class depends on. */
    private static Set<String> targets(JavaClass type, List<String> basePackages) {
        String base = HexagonalRules.owner(type.getPackageName(), basePackages);
        Set<String> targets = new TreeSet<>();
        for (var dependency : type.getDirectDependenciesFromSelf()) {
            JavaClass target = dependency.getTargetClass().getBaseComponentType();
            String targetPackage = target.getPackageName();
            if (!targetPackage.equals(type.getPackageName())
                    && base.equals(HexagonalRules.owner(targetPackage, basePackages))) {
                targets.add(targetPackage);
            }
        }
        return targets;
    }

    /** Package to the members of its cycle, for strongly connected components of two or more packages. */
    static Map<String, Set<String>> cycles(Map<String, Set<String>> graph) {
        var tarjan = new Tarjan(graph);
        graph.keySet().forEach(tarjan::visit);
        Map<String, Set<String>> cycles = new HashMap<>();
        for (Set<String> component : tarjan.components) {
            if (component.size() > 1) {
                component.forEach(member -> cycles.put(member, component));
            }
        }
        return cycles;
    }

    /** Tarjan's strongly connected components; recursion depth is bounded by the package count. */
    private static final class Tarjan {
        private final Map<String, Set<String>> graph;
        private final Map<String, Integer> index = new HashMap<>();
        private final Map<String, Integer> low = new HashMap<>();
        private final Deque<String> stack = new ArrayDeque<>();
        private final Set<String> onStack = new TreeSet<>();
        private final List<Set<String>> components = new ArrayList<>();

        Tarjan(Map<String, Set<String>> graph) {
            this.graph = graph;
        }

        void visit(String node) {
            if (index.containsKey(node)) {
                return;
            }
            index.put(node, index.size());
            low.put(node, index.get(node));
            stack.push(node);
            onStack.add(node);
            for (String next : graph.getOrDefault(node, Set.of())) {
                if (!index.containsKey(next)) {
                    visit(next);
                    low.put(node, Math.min(low.get(node), low.get(next)));
                } else if (onStack.contains(next)) {
                    low.put(node, Math.min(low.get(node), index.get(next)));
                }
            }
            if (low.get(node).equals(index.get(node))) {
                Set<String> component = new TreeSet<>();
                String member;
                do {
                    member = stack.pop();
                    onStack.remove(member);
                    component.add(member);
                } while (!member.equals(node));
                components.add(component);
            }
        }
    }
}
