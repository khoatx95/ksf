package com.kbi.factory.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * What reapplying a run onto a changed {@code main} does to its files (PRD-014 FR-002). A file that
 * only {@code main} changed takes its new text; one that both changed keeps both, between marks,
 * for the agent to resolve.
 *
 * @param changes what the run's files have to become
 * @param conflicts the paths that hold marks
 */
public record Reapplication(List<FileChange> changes, List<String> conflicts) {

  /** The line that opens a conflict; no file is accepted that still holds it. */
  public static final String MARK = "<<<<<<< main";

  private static final String MIDDLE = "=======";
  private static final String END = ">>>>>>> run";

  /** What a Git host creates with a new repository; the run's file may replace it. */
  private static final Set<String> REPLACEABLE = Set.of(".gitignore", "LICENSE", "README.md");

  /** Keeps its own copies. */
  public Reapplication {
    changes = List.copyOf(changes);
    conflicts = List.copyOf(conflicts);
  }

  /** Whether the text still holds a conflict. */
  public static boolean marked(String text) {
    return text.lines().anyMatch(MARK::equals);
  }

  /**
   * Reapplies what changed on {@code main} from {@code before} to {@code now} onto the run's files.
   *
   * @param scaffold the files the run was scaffolded with
   * @param run the run's files
   */
  public static Reapplication of(
      MainSnapshot before, MainSnapshot now, Scaffold scaffold, ProjectTree run) {
    Map<String, String> old = before.texts();
    Map<String, String> current = now.texts();
    Set<String> paths = new TreeSet<>(old.keySet());
    paths.addAll(current.keySet());
    paths.removeIf(path -> Objects.equals(old.get(path), current.get(path)));
    List<FileChange> changes = new ArrayList<>();
    List<String> conflicts = new ArrayList<>();
    for (String path : paths) {
      String ours = run.files().get(path);
      String theirs = current.get(path);
      String ancestor = old.get(path);
      if (ancestor == null) {
        ancestor = scaffold.file(path).map(SourceFile::text).orElse(null);
      }
      if (Objects.equals(ours, theirs) || Objects.equals(theirs, ancestor)) {
        continue;
      }
      if (Objects.equals(ours, ancestor)) {
        changes.add(new FileChange(path, theirs));
      } else if (!REPLACEABLE.contains(path)) {
        changes.add(new FileChange(path, both(theirs, ours)));
        conflicts.add(path);
      }
    }
    return new Reapplication(changes, conflicts);
  }

  /** Both texts, with the marks around what differs between them. A removed file has no lines. */
  private static String both(@Nullable String theirs, @Nullable String ours) {
    List<String> main = theirs == null ? List.of() : theirs.lines().toList();
    List<String> mine = ours == null ? List.of() : ours.lines().toList();
    int shorter = Math.min(main.size(), mine.size());
    int head = 0;
    while (head < shorter && main.get(head).equals(mine.get(head))) {
      head++;
    }
    int tail = 0;
    while (tail < shorter - head
        && main.get(main.size() - 1 - tail).equals(mine.get(mine.size() - 1 - tail))) {
      tail++;
    }
    List<String> lines = new ArrayList<>(main.subList(0, head));
    lines.add(MARK);
    lines.addAll(main.subList(head, main.size() - tail));
    lines.add(MIDDLE);
    lines.addAll(mine.subList(head, mine.size() - tail));
    lines.add(END);
    lines.addAll(main.subList(main.size() - tail, main.size()));
    return String.join("\n", lines) + "\n";
  }

  /** This reapplication applied to the run's files. */
  public ProjectTree applied(ProjectTree run) {
    return run.with(
        new CodeChange(
            changes.stream()
                .filter(change -> change.text() != null)
                .map(change -> new SourceFile(change.path(), Objects.requireNonNull(change.text())))
                .toList(),
            changes.stream().filter(change -> change.text() == null).map(FileChange::path).toList(),
            null));
  }
}
