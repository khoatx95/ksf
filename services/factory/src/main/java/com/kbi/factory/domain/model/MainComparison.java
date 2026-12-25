package com.kbi.factory.domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * What publishing a run's files onto {@code main} would run into (PRD-012 FR-002). Files are given
 * as their path and the Git host's ID of their content.
 *
 * @param conflicts why the files cannot be published, by path; empty when they can
 * @param deletions the files of {@code main} that the run removed
 */
public record MainComparison(List<String> conflicts, List<String> deletions) {

  private static final String MIGRATIONS = "src/main/resources/" + MigrationFile.DIRECTORY;

  /** What a Git host creates with a new repository; the run's file may replace it. */
  private static final Set<String> REPLACEABLE = Set.of(".gitignore", "LICENSE", "README.md");

  /** Keeps its own copies. */
  public MainComparison {
    conflicts = List.copyOf(conflicts);
    deletions = List.copyOf(deletions);
  }

  /**
   * Compares. A file of {@code main} conflicts when the run changes it too: it differs from what
   * the run started from and from what the run made of it. A new migration conflicts unless its
   * version is above every version on {@code main}.
   *
   * @param main the files on {@code main}
   * @param base the files the run started from
   * @param ours the files of the run
   */
  public static MainComparison of(
      Map<String, String> main, Map<String, String> base, Map<String, String> ours) {
    Map<String, String> conflicts = new TreeMap<>();
    List<String> deletions = new ArrayList<>();
    ours.forEach((path, content) -> {
      String there = main.get(path);
      if (there != null
          && !there.equals(content)
          && !there.equals(base.get(path))
          && !REPLACEABLE.contains(path)) {
        conflicts.put(path, path + " was changed on main");
      }
    });
    base.forEach((path, content) -> {
      String there = main.get(path);
      if (there != null && !ours.containsKey(path)) {
        if (there.equals(content)) {
          deletions.add(path);
        } else {
          conflicts.put(path, path + " was changed on main and removed by the run");
        }
      }
    });
    migrationConflicts(main, ours, conflicts);
    deletions.sort(Comparator.naturalOrder());
    return new MainComparison(List.copyOf(conflicts.values()), deletions);
  }

  private static void migrationConflicts(
      Map<String, String> main, Map<String, String> ours, Map<String, String> conflicts) {
    Optional<List<Integer>> newest =
        main.keySet().stream()
            .flatMap(path -> version(path).stream())
            .max(MigrationFile::compareVersions);
    if (newest.isEmpty()) {
      return;
    }
    ours.forEach((path, content) -> {
      Optional<List<Integer>> version = version(path);
      if (version.isPresent()
          && !Objects.equals(main.get(path), content)
          && MigrationFile.compareVersions(version.get(), newest.get()) <= 0) {
        conflicts.put(
            path, path + " has a version that main already has or has passed; number it higher");
      }
    });
  }

  private static Optional<List<Integer>> version(String path) {
    return path.startsWith(MIGRATIONS)
        ? MigrationFile.versionOf(path.substring(MIGRATIONS.length()))
        : Optional.empty();
  }
}
