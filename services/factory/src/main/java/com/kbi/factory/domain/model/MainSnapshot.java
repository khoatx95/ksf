package com.kbi.factory.domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The text files of {@code main} in a project's repository at one commit (PRD-014). A run keeps the
 * ones it saw, so that it knows what changed on {@code main} since.
 */
public record MainSnapshot(String commit, List<MainFile> files) {

  /** Where a published project keeps its contract. */
  public static final String CONTRACT = "api/openapi.yaml";

  /** Where a published project keeps its migrations. */
  public static final String MIGRATIONS = "src/main/resources/" + MigrationFile.DIRECTORY;

  private static final Pattern SPEC = Pattern.compile("docs/spec/spec-([1-9][0-9]{0,8})\\.json");

  /** Keeps its own copy. */
  public MainSnapshot {
    files = List.copyOf(files);
  }

  /** The texts by path. */
  public Map<String, String> texts() {
    return files.stream()
        .collect(Collectors.toMap(MainFile::path, MainFile::text, (a, b) -> a, TreeMap::new));
  }

  /** The Git host's content IDs by path. */
  public Map<String, String> ids() {
    return files.stream()
        .collect(Collectors.toMap(MainFile::path, MainFile::contentId, (a, b) -> a, TreeMap::new));
  }

  /**
   * Whether {@code main} holds a product that the factory published, which the next run changes. It
   * then holds the spec it was published with.
   */
  public boolean isProduct() {
    return specPath().isPresent();
  }

  /** The path of the current spec: the published one with the highest number. */
  public Optional<String> specPath() {
    return files.stream()
        .map(MainFile::path)
        .filter(path -> SPEC.matcher(path).matches())
        .max(Comparator.comparingInt(MainSnapshot::specNumber));
  }

  /** The API contract; empty when this is no product or it has none. */
  public Optional<String> contract() {
    return isProduct() ? Optional.ofNullable(texts().get(CONTRACT)) : Optional.empty();
  }

  /** The migrations of the product, in the order of their names; none when this is no product. */
  public List<MigrationFile> migrations() {
    if (!isProduct()) {
      return List.of();
    }
    List<MigrationFile> migrations = new ArrayList<>();
    texts()
        .forEach((path, text) -> {
          if (path.startsWith(MIGRATIONS)
              && MigrationFile.versionOf(path.substring(MIGRATIONS.length())).isPresent()) {
            migrations.add(new MigrationFile(path.substring(MIGRATIONS.length()), text));
          }
        });
    return migrations;
  }

  /**
   * Whether the contract or the migrations of the product differ in {@code now}, given as the
   * content IDs of its files by path (PRD-014 FR-003).
   */
  public boolean designChanged(Map<String, String> now) {
    return !design(ids()).equals(design(now));
  }

  /** What a design was made against: nothing where there is no product. */
  private static Map<String, String> design(Map<String, String> ids) {
    if (ids.keySet().stream().noneMatch(path -> SPEC.matcher(path).matches())) {
      return Map.of();
    }
    Map<String, String> design = new TreeMap<>(ids);
    design.keySet().removeIf(path -> !CONTRACT.equals(path) && !path.startsWith(MIGRATIONS));
    return design;
  }

  /**
   * The files that a run is compared with when it is published (PRD-012 FR-002). A run that was
   * scaffolded from a product started from {@code main}; any other started from its scaffold, and
   * from {@code main} where it has been reapplied onto a change of it.
   *
   * @param atScaffold what {@code main} held when the run was scaffolded
   * @param latest what {@code main} held when the run last took it
   * @param scaffold the files the run was scaffolded with
   * @param touched the paths the run holds now or removed
   */
  public static List<SourceFile> startedFrom(
      MainSnapshot atScaffold,
      MainSnapshot latest,
      List<SourceFile> scaffold,
      List<String> touched) {
    Map<String, String> base =
        scaffold.stream()
            .collect(
                Collectors.toMap(SourceFile::path, SourceFile::text, (a, b) -> a, TreeMap::new));
    Map<String, String> now = latest.texts();
    if (atScaffold.isProduct()) {
      for (String path : touched) {
        String there = now.get(path);
        if (there != null) {
          base.putIfAbsent(path, there);
        }
      }
      base.replaceAll((path, text) -> now.getOrDefault(path, text));
    } else {
      Map<String, String> before = atScaffold.ids();
      latest.files().stream()
          .filter(file -> !Objects.equals(before.get(file.path()), file.contentId()))
          .forEach(file -> base.put(file.path(), file.text()));
    }
    return base.entrySet().stream()
        .map(file -> new SourceFile(file.getKey(), file.getValue()))
        .toList();
  }

  private static int specNumber(String path) {
    Matcher matcher = SPEC.matcher(path);
    return matcher.matches() ? Integer.parseInt(matcher.group(1)) : 0;
  }

  /** A text file of {@code main}, with the ID the Git host gives its content. */
  public record MainFile(String path, String contentId, String text) {

    /** The files by content ID, whose texts need not be read again. */
    public static Map<String, MainFile> byContent(List<MainFile> files) {
      return files.stream()
          .collect(Collectors.toMap(MainFile::contentId, Function.identity(), (a, b) -> a));
    }
  }
}
