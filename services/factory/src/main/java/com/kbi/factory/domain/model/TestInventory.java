package com.kbi.factory.domain.model;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The tests that Java test sources declare, to see which ones a change removed (PRD-010 FR-004). A
 * disabled test does not count: it no longer tests anything. The sources are only read.
 */
public final class TestInventory {

  private static final String ROOT = "src/test/java/";
  private static final Set<String> TESTS =
      Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory", "TestTemplate");
  private static final Set<String> TYPES = Set.of("class", "record", "interface", "enum");

  /** A comment or a literal, which may hold anything that looks like code. */
  private static final Pattern NOT_CODE =
      Pattern.compile(
          "//[^\n]*+|/\\*(?s:.*?)\\*/|\"\"\"(?s:.*?)\"\"\""
              + "|\"[^\"\\\\\n]*+(?:\\\\.[^\"\\\\\n]*+)*+\"|'(?:\\\\[^\n]|[^'\\\\\n])[^'\n]{0,8}'");

  private static final Pattern TOKEN = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$.]*+|[@(){};=]");

  private TestInventory() {}

  /**
   * The tests of one file, each as its class and method name; empty for a file that is not a Java
   * test source.
   */
  public static Set<String> of(String path, String text) {
    if (!path.startsWith(ROOT) || !path.endsWith(".java")) {
      return Set.of();
    }
    int slash = path.lastIndexOf('/');
    String folder = slash < ROOT.length() ? "" : path.substring(ROOT.length(), slash + 1);
    Scan scan = new Scan(folder.replace('/', '.'));
    Matcher matcher = TOKEN.matcher(NOT_CODE.matcher(text).replaceAll(" \"\" "));
    while (matcher.find()) {
      scan.take(matcher.group());
    }
    return scan.found;
  }

  /** The tests of all the files. */
  public static Set<String> of(List<SourceFile> files) {
    Set<String> found = new LinkedHashSet<>();
    files.forEach(file -> found.addAll(of(file.path(), file.text())));
    return found;
  }

  /** Reads one file token by token. */
  private static final class Scan {

    private final String folder;
    private final Set<String> found = new LinkedHashSet<>();
    private final Deque<Type> types = new ArrayDeque<>();
    private String previous = "";
    private @Nullable String declared;
    private int braces;
    private int parentheses;
    private boolean annotationName;
    private boolean test;
    private boolean disabled;

    private Scan(String folder) {
      this.folder = folder;
    }

    private void take(String token) {
      switch (token) {
        case "(" -> open();
        case ")" -> parentheses = Math.max(0, parentheses - 1);
        case "{" -> enter();
        case "}" -> leave();
        case ";", "=" -> forget();
        case "@" -> {}
        default -> word(token);
      }
      annotationName = "@".equals(previous);
      previous = token;
    }

    private void word(String word) {
      if ("@".equals(previous)) {
        annotation(word.substring(word.lastIndexOf('.') + 1));
      } else if (TYPES.contains(previous) && declared == null) {
        declared = word;
      }
    }

    private void annotation(String name) {
      if (parentheses > 0) {
        return;
      }
      test |= TESTS.contains(name);
      disabled |= name.startsWith("Disabled") || name.startsWith("Enabled");
    }

    /** The name before the first parenthesis outside an annotation is a method's. */
    private void open() {
      boolean method = parentheses == 0 && !annotationName && !"@".equals(previous);
      if (method && test && !disabled && declared == null) {
        add(previous);
      }
      parentheses++;
    }

    private void add(String method) {
      if (types.isEmpty() || types.stream().anyMatch(Type::disabled)) {
        return;
      }
      StringBuilder name = new StringBuilder(folder);
      types.descendingIterator().forEachRemaining(type -> name.append(type.name()).append('$'));
      name.setCharAt(name.length() - 1, '#');
      found.add(name.append(method).toString());
      test = false;
    }

    private void enter() {
      if (parentheses > 0) {
        return;
      }
      braces++;
      if (declared != null) {
        types.push(new Type(declared, braces, disabled));
        declared = null;
      }
      forget();
    }

    private void leave() {
      if (parentheses > 0) {
        return;
      }
      if (!types.isEmpty() && types.element().depth() == braces) {
        types.pop();
      }
      braces--;
      forget();
    }

    private void forget() {
      if (parentheses == 0 && declared == null) {
        test = false;
        disabled = false;
      }
    }
  }

  private record Type(String name, int depth, boolean disabled) {}
}
