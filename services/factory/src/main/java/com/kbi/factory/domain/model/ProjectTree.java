package com.kbi.factory.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Every file of a project at one code version, by its path. */
public record ProjectTree(NavigableMap<String, String> files) {

  /** A JUnit tag that names a numbered rule (DEC-022). */
  private static final Pattern RULE_TAG =
      Pattern.compile("@(?:org\\.junit\\.jupiter\\.api\\.)?Tag\\(\\s*\"(BR-[0-9]{3,})\"\\s*\\)");

  /** Keeps its own copy. */
  public ProjectTree {
    files = Collections.unmodifiableNavigableMap(new TreeMap<>(files));
  }

  /** The scaffolded project after the changes of its code versions, applied in their order. */
  public static ProjectTree of(Scaffold scaffold, List<FileChange> changes) {
    NavigableMap<String, String> files = new TreeMap<>();
    scaffold.files().forEach(file -> files.put(file.path(), file.text()));
    for (FileChange change : changes) {
      String text = change.text();
      if (text == null) {
        files.remove(change.path());
      } else {
        files.put(change.path(), text);
      }
    }
    return new ProjectTree(files);
  }

  /**
   * The files as they are built and published: the build file with a dependency on each of the
   * libraries the code asked for.
   */
  public List<SourceFile> built(List<String> libraries) {
    return files.entrySet().stream()
        .map(file ->
            new SourceFile(
                file.getKey(),
                "pom.xml".equals(file.getKey())
                    ? ProjectPom.withLibraries(file.getValue(), libraries)
                    : file.getValue()))
        .toList();
  }

  /** This project after the change. */
  public ProjectTree with(CodeChange change) {
    NavigableMap<String, String> changed = new TreeMap<>(files);
    change.deletions().forEach(changed::remove);
    change.files().forEach(file -> changed.put(file.path(), file.text()));
    return new ProjectTree(changed);
  }

  /** The numbered rules that the tests name, each once, in order. */
  public List<String> rules() {
    List<String> rules = new ArrayList<>();
    files
        .tailMap("src/test/")
        .headMap("src/test0")
        .values()
        .forEach(text -> {
          Matcher matcher = RULE_TAG.matcher(text);
          while (matcher.find()) {
            rules.add(matcher.group(1));
          }
        });
    return rules.stream().sorted().distinct().toList();
  }
}
