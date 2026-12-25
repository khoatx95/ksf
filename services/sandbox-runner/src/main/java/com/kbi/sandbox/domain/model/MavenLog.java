package com.kbi.sandbox.domain.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the log of a Maven build. */
public final class MavenLog {

  private static final int MAX_ERRORS = 100;
  private static final int MAX_LINE = 500;
  private static final String ERROR = "[ERROR]";

  /** Maven's advice about itself, which says nothing about the code. */
  private static final Pattern ADVICE =
      Pattern.compile(
          "(-> \\[Help \\d+]|\\[Help \\d+]|To see the full stack trace|Re-run Maven"
              + "|For more information|After correcting the problems|mvn <args>"
              + "|Please (read|refer)|See \\S*(surefire|failsafe)-reports|See dump files)");

  private static final List<Pattern> MISSING =
      List.of(
          Pattern.compile("Could not find artifact ([\\w.+-]+(?::[\\w.+-]+){2,4}) in "),
          Pattern.compile("([\\w.+-]+(?::[\\w.+-]+){2,4}) was not found in "),
          Pattern.compile("([\\w.+-]+(?::[\\w.+-]+){2,4}) \\(absent\\)"));

  /** Maven says "could not find" for what is not there, and this for what did not arrive. */
  private static final Pattern NOT_TRANSFERRED =
      Pattern.compile("(?m)^\\[ERROR].*Could not transfer (artifact|metadata) ");

  private MavenLog() {}

  /**
   * The errors to read first: the summary of the failed tests, then every other error line. Paths
   * are relative to the project.
   */
  public static List<String> errors(String log) {
    List<String> summary = new ArrayList<>();
    List<String> others = new ArrayList<>();
    boolean inSummary = false;
    for (String raw : log.lines().toList()) {
      int at = raw.indexOf(ERROR);
      if (at < 0) {
        continue;
      }
      String line = raw.substring(at + ERROR.length()).replace("/tmp/work/", "").stripTrailing();
      if (line.isBlank() || ADVICE.matcher(line.strip()).lookingAt()) {
        continue;
      }
      inSummary = startsSummary(line) || (inSummary && line.startsWith("   "));
      (inSummary ? summary : others).add(shortened(line.strip()));
    }
    summary.addAll(others);
    return summary.stream().distinct().limit(MAX_ERRORS).toList();
  }

  /** Whether the repository failed to hand over what it was asked for: not the code's fault. */
  public static boolean transferFailed(String log) {
    return NOT_TRANSFERRED.matcher(log).find();
  }

  /** The artifacts that the repository did not have. */
  public static List<String> missingArtifacts(String log) {
    Set<String> missing = new LinkedHashSet<>();
    for (Pattern pattern : MISSING) {
      Matcher found = pattern.matcher(log);
      while (found.find()) {
        missing.add(found.group(1));
      }
    }
    return List.copyOf(missing);
  }

  private static boolean startsSummary(String line) {
    String heading = line.strip();
    return "Failures:".equals(heading) || "Errors:".equals(heading);
  }

  private static String shortened(String line) {
    return line.length() <= MAX_LINE ? line : line.substring(0, MAX_LINE);
  }
}
