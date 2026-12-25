package com.kbi.factory.domain.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** One Flyway migration of a submitted schema (PRD-005 FR-002). */
public record MigrationFile(String name, String sql) {

  /** Where the files of a design keep their migrations. */
  public static final String DIRECTORY = "db/migration/";

  /** A versioned migration: V, the version, two underscores, a description. No path. */
  private static final Pattern NAME =
      Pattern.compile("V([0-9]{1,9}(?:[._][0-9]{1,9}){0,4})__[A-Za-z0-9_]{1,100}\\.sql");

  /** The version of the migration with this file name; empty when the name is not one. */
  public static Optional<List<Integer>> versionOf(String name) {
    Matcher matcher = NAME.matcher(name);
    if (!matcher.matches()) {
      return Optional.empty();
    }
    List<Integer> parts = new ArrayList<>();
    for (String part : matcher.group(1).split("[._]", -1)) {
      parts.add(Integer.parseInt(part));
    }
    return Optional.of(parts);
  }

  /** Orders two versions as Flyway does: by number, where a missing part counts as zero. */
  public static int compareVersions(List<Integer> first, List<Integer> second) {
    for (int i = 0; i < Math.max(first.size(), second.size()); i++) {
      int compared =
          Integer.compare(
              i < first.size() ? first.get(i) : 0, i < second.size() ? second.get(i) : 0);
      if (compared != 0) {
        return compared;
      }
    }
    return 0;
  }

  /** The path of the file within its design. */
  public String path() {
    return DIRECTORY + name;
  }

  /** The migrations of {@code submitted} whose names {@code existing} does not have. */
  public static List<MigrationFile> added(
      List<MigrationFile> existing, List<MigrationFile> submitted) {
    Set<String> names = existing.stream().map(MigrationFile::name).collect(Collectors.toSet());
    return submitted.stream().filter(file -> !names.contains(file.name())).toList();
  }

  /**
   * What is wrong with a design's migrations for a product that has {@code existing} ones (PRD-014
   * FR-004): each of those has to be there unchanged, and each new one has to come after them.
   */
  public static List<SubmissionError> changeProblems(
      List<MigrationFile> existing, List<MigrationFile> submitted) {
    Map<String, String> texts =
        submitted.stream()
            .collect(Collectors.toMap(MigrationFile::name, MigrationFile::sql, (a, b) -> a));
    List<SubmissionError> problems = new ArrayList<>();
    for (MigrationFile file : existing) {
      String text = texts.get(file.name());
      if (!file.sql().equals(text)) {
        problems.add(
            new SubmissionError(
                file.path(),
                text == null
                    ? "The product has this migration; send it unchanged"
                    : "An existing migration must not change; add a new one"));
      }
    }
    Optional<List<Integer>> newest =
        existing.stream()
            .flatMap(file -> versionOf(file.name()).stream())
            .max(MigrationFile::compareVersions);
    if (newest.isPresent()) {
      for (MigrationFile file : added(existing, submitted)) {
        if (versionOf(file.name())
            .filter(version -> compareVersions(version, newest.get()) <= 0)
            .isPresent()) {
          problems.add(
              new SubmissionError(
                  file.path(), "A new migration needs a version above the product's latest"));
        }
      }
    }
    return problems;
  }

  /** What is wrong with the names: a name Flyway would not run, or a version used twice. */
  public static List<SubmissionError> nameProblems(List<MigrationFile> files) {
    List<SubmissionError> problems = new ArrayList<>();
    Map<String, String> versions = new HashMap<>();
    for (MigrationFile file : files) {
      Matcher matcher = NAME.matcher(file.name());
      if (!matcher.matches()) {
        problems.add(
            new SubmissionError(
                file.path(),
                "Name a versioned migration V<version>__<description>.sql, such as"
                    + " V1__create_order.sql, without a directory"));
        continue;
      }
      String other = versions.putIfAbsent(normalized(matcher.group(1)), file.name());
      if (other != null) {
        problems.add(new SubmissionError(file.path(), "Has the same version as " + other));
      }
    }
    return problems;
  }

  /** The version as Flyway compares it: by number, ignoring trailing zero parts. */
  private static String normalized(String version) {
    List<String> parts = new ArrayList<>();
    for (String part : version.split("[._]", -1)) {
      parts.add(String.valueOf(Integer.parseInt(part)));
    }
    while (parts.size() > 1 && "0".equals(parts.get(parts.size() - 1))) {
      parts.remove(parts.size() - 1);
    }
    return String.join(".", parts);
  }
}
