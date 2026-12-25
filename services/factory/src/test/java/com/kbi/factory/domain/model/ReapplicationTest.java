package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ReapplicationTest {

  @Test
  void takesWhatOnlyMainChanged() {
    Reapplication result =
        reapply(Map.of("a", "one", "b", "old"), Map.of("a", "two"), Map.of("a", "one", "b", "old"));

    assertThat(result.conflicts()).isEmpty();
    assertThat(result.changes())
        .containsExactly(new FileChange("a", "two"), new FileChange("b", null));
  }

  @Test
  void keepsWhatOnlyTheRunChangedAndWhatBothWroteAlike() {
    Reapplication result =
        reapply(
            Map.of("a", "one", "b", "one"),
            Map.of("a", "one", "b", "same", "c", "new"),
            Map.of("a", "mine", "b", "same", "c", "new"));

    assertThat(result.changes()).isEmpty();
    assertThat(result.conflicts()).isEmpty();
  }

  @Test
  void marksOnlyWhatDiffersWhereBothChanged() {
    Reapplication result =
        reapply(
            Map.of("a", "head\nold\ntail\n"),
            Map.of("a", "head\ntheirs\ntail\n"),
            Map.of("a", "head\nmine\ntail\n"));

    assertThat(result.conflicts()).containsExactly("a");
    String text = result.changes().get(0).text();
    assertThat(text).isEqualTo("head\n<<<<<<< main\ntheirs\n=======\nmine\n>>>>>>> run\ntail\n");
    assertThat(Reapplication.marked(String.valueOf(text))).isTrue();
  }

  @Test
  void marksFilesThatOneSideRemoved() {
    Reapplication removedByTheRun = reapply(Map.of("a", "one\n"), Map.of("a", "two\n"), Map.of());
    Reapplication removedOnMain = reapply(Map.of("a", "one\n"), Map.of(), Map.of("a", "mine\n"));

    assertThat(removedByTheRun.changes())
        .containsExactly(new FileChange("a", "<<<<<<< main\ntwo\n=======\n>>>>>>> run\n"));
    assertThat(removedOnMain.changes())
        .containsExactly(new FileChange("a", "<<<<<<< main\n=======\nmine\n>>>>>>> run\n"));
  }

  @Test
  void leavesTheRunsReadmeAndItsOwnNewFiles() {
    Reapplication result =
        reapply(
            Map.of("README.md", "old"),
            Map.of("README.md", "theirs"),
            Map.of("README.md", "mine", "added", "by the run"));

    assertThat(result.changes()).isEmpty();
    assertThat(result.conflicts()).isEmpty();
    assertThat(result.applied(tree(Map.of("added", "by the run"))).files())
        .containsOnlyKeys("added");
  }

  /** A run whose scaffold was what {@code main} held before. */
  private static Reapplication reapply(
      Map<String, String> before, Map<String, String> now, Map<String, String> run) {
    Scaffold scaffold =
        new Scaffold(
            new StarterRef("spring-backend", "1.0.0"),
            before.entrySet().stream()
                .map(file -> new SourceFile(file.getKey(), file.getValue()))
                .toList(),
            List.of());
    return Reapplication.of(snapshot(before), snapshot(now), scaffold, tree(run));
  }

  private static ProjectTree tree(Map<String, String> files) {
    return new ProjectTree(new java.util.TreeMap<>(files));
  }

  private static MainSnapshot snapshot(Map<String, String> files) {
    List<MainSnapshot.MainFile> found = new ArrayList<>();
    files.forEach((path, text) -> found.add(new MainSnapshot.MainFile(path, id(text), text)));
    return new MainSnapshot("commit", found);
  }

  private static String id(@Nullable String text) {
    return Integer.toHexString(String.valueOf(text).hashCode());
  }
}
