package com.kbi.factory.domain.model;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * What a change to a project may be (PRD-008 FR-002): paths inside the project and none that the
 * scaffold locks, on any file system. One broken rule refuses the whole change.
 */
public final class CodeRules {

  private static final int MAX_PATH = 300;
  private static final int MAX_FILES = 2000;
  private static final int MAX_LIBRARIES = 50;
  private static final int MAX_ERRORS = 50;
  private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9._@+$-]+");
  private static final Pattern LIBRARY =
      Pattern.compile("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+(?::[A-Za-z0-9_.+-]+)?");

  private CodeRules() {}

  /**
   * What is wrong with the change to the project; empty when nothing is. At most the first errors
   * are named.
   */
  public static List<SubmissionError> problems(
      CodeChange change, Scaffold scaffold, ProjectTree base) {
    List<SubmissionError> errors = new ArrayList<>();
    if (change.files().size() + change.deletions().size() > MAX_FILES) {
      errors.add(new SubmissionError("files", "At most " + MAX_FILES + " files at once"));
      return errors;
    }
    paths(change, scaffold, errors);
    contents(change, errors);
    change.deletions().stream()
        .filter(path -> !base.files().containsKey(path))
        .forEach(path ->
            errors.add(new SubmissionError(location(path), "The project has no such file")));
    libraries(change.libraries(), errors);
    if (errors.isEmpty()) {
      ProjectTree changed = base.with(change);
      collisions(changed, errors);
      unresolved(base, changed, errors);
    }
    return errors.stream().limit(MAX_ERRORS).toList();
  }

  private static void paths(CodeChange change, Scaffold scaffold, List<SubmissionError> errors) {
    List<String> paths = new ArrayList<>(change.deletions());
    change.files().forEach(file -> paths.add(file.path()));
    Set<String> seen = new HashSet<>();
    for (String path : paths) {
      Optional<String> problem = pathProblem(path).or(() -> lockProblem(path, scaffold));
      problem.ifPresent(message -> errors.add(new SubmissionError(location(path), message)));
      if (!seen.add(lower(path))) {
        errors.add(new SubmissionError(location(path), "Name each file once"));
      }
    }
  }

  private static Optional<String> pathProblem(String path) {
    if (path.length() > MAX_PATH) {
      return Optional.of("A path has at most " + MAX_PATH + " characters");
    }
    for (String segment : path.split("/", -1)) {
      if (!SEGMENT.matcher(segment).matches() || ".".equals(segment) || "..".equals(segment)) {
        return Optional.of("Not a relative path inside the project");
      }
      if (lower(segment).startsWith(".git") && !".gitkeep".equals(segment)) {
        return Optional.of("Git's own files belong to the factory");
      }
    }
    return Optional.empty();
  }

  /** Ignores case: the same file on a case-insensitive file system. */
  private static Optional<String> lockProblem(String path, Scaffold scaffold) {
    String asked = lower(path);
    boolean locked =
        scaffold.locked().stream()
            .map(CodeRules::lower)
            .anyMatch(entry ->
                entry.endsWith("/")
                    ? asked.startsWith(entry) || (asked + "/").equals(entry)
                    : asked.equals(entry) || asked.startsWith(entry + "/"));
    return locked ? Optional.of("The path is locked") : Optional.empty();
  }

  /** Text that reaches the database and the build exactly as sent. */
  private static void contents(CodeChange change, List<SubmissionError> errors) {
    change.files().stream()
        .filter(file ->
            file.text().indexOf('\0') >= 0
                || !StandardCharsets.UTF_8.newEncoder().canEncode(file.text()))
        .forEach(file ->
            errors.add(new SubmissionError(location(file.path()), "Only text files are accepted")));
  }

  private static void libraries(@Nullable List<String> libraries, List<SubmissionError> errors) {
    if (libraries == null) {
      return;
    }
    if (libraries.size() > MAX_LIBRARIES) {
      errors.add(new SubmissionError("libraries", "At most " + MAX_LIBRARIES + " libraries"));
      return;
    }
    Set<String> seen = new HashSet<>();
    for (String library : libraries) {
      if (!LIBRARY.matcher(library).matches()) {
        errors.add(
            new SubmissionError(
                "libraries/" + library, "Write group:artifact or group:artifact:version"));
      } else if (!seen.add(library.split(":", 3)[0] + ':' + library.split(":", 3)[1])) {
        errors.add(new SubmissionError("libraries/" + library, "Name each library once"));
      }
    }
  }

  /** No two files that differ only in case, and no file where another needs a directory. */
  private static void collisions(ProjectTree tree, List<SubmissionError> errors) {
    Map<String, String> files = new HashMap<>();
    for (String path : tree.files().keySet()) {
      String other = files.put(lower(path), path);
      if (other != null) {
        errors.add(new SubmissionError(location(path), "Differs only in case from " + other));
      }
    }
    for (String path : tree.files().keySet()) {
      for (int slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) {
        if (files.containsKey(lower(path.substring(0, slash)))) {
          errors.add(
              new SubmissionError(
                  location(path), path.substring(0, slash) + " is a file, not a directory"));
        }
      }
    }
  }

  /** Every conflict that the factory marked has to be resolved (PRD-014 FR-002). */
  private static void unresolved(
      ProjectTree base, ProjectTree changed, List<SubmissionError> errors) {
    changed
        .files()
        .forEach((path, text) -> {
          String before = base.files().get(path);
          if (before != null && Reapplication.marked(before) && Reapplication.marked(text)) {
            errors.add(
                new SubmissionError(location(path), "Resolve the conflict with main marked here"));
          }
        });
  }

  private static String location(String path) {
    return "files/" + path;
  }

  private static String lower(String text) {
    return text.toLowerCase(Locale.ROOT);
  }
}
