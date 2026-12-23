package com.kbi.factory.domain.model;

import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The paths under which an agent reads the files of a project (PRD-004 FR-007). */
public final class ProjectFilePath {

  /** The coding rules of generated projects. */
  public static final String CODING_RULES = "rules/coding-rules.md";

  private static final Pattern INPUT = Pattern.compile("input/([1-9][0-9]{0,8})");

  private ProjectFilePath() {}

  /** The path of an input version. */
  public static String input(int version) {
    return "input/" + version;
  }

  /** The input version the path names; empty when it names none. */
  public static OptionalInt inputVersion(String path) {
    Matcher matcher = INPUT.matcher(path);
    return matcher.matches()
        ? OptionalInt.of(Integer.parseInt(matcher.group(1)))
        : OptionalInt.empty();
  }
}
