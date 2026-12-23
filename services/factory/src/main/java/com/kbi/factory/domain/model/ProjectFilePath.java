package com.kbi.factory.domain.model;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The paths under which an agent reads the files of a project (PRD-004 FR-007). */
public final class ProjectFilePath {

  /** The coding rules of generated projects. */
  public static final String CODING_RULES = "rules/coding-rules.md";

  /** The shape {@code submit_spec} takes. */
  public static final String SPEC_SCHEMA = "rules/spec-schema.json";

  private static final Pattern INPUT = Pattern.compile("input/([1-9][0-9]{0,8})");
  private static final Pattern SPEC = Pattern.compile("spec/([1-9][0-9]{0,8})");
  private static final Pattern DESIGN_FILE = Pattern.compile("design/([1-9][0-9]{0,8})/(.+)");

  private ProjectFilePath() {}

  /** The path of an input version. */
  public static String input(int version) {
    return "input/" + version;
  }

  /** The path of a spec version. */
  public static String spec(int version) {
    return "spec/" + version;
  }

  /** The path of a file of a design version. */
  public static String design(int version, String file) {
    return "design/" + version + "/" + file;
  }

  /** The input version the path names; empty when it names none. */
  public static OptionalInt inputVersion(String path) {
    return version(INPUT, path);
  }

  /** The spec version the path names; empty when it names none. */
  public static OptionalInt specVersion(String path) {
    return version(SPEC, path);
  }

  /** The design version and file the path names; empty when it names none. */
  public static Optional<DesignFile> designFile(String path) {
    Matcher matcher = DESIGN_FILE.matcher(path);
    return matcher.matches()
        ? Optional.of(new DesignFile(Integer.parseInt(matcher.group(1)), matcher.group(2)))
        : Optional.empty();
  }

  private static OptionalInt version(Pattern pattern, String path) {
    Matcher matcher = pattern.matcher(path);
    return matcher.matches()
        ? OptionalInt.of(Integer.parseInt(matcher.group(1)))
        : OptionalInt.empty();
  }

  /** A file of a design version, by its path within the design. */
  public record DesignFile(int version, String file) {}
}
