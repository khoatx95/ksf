package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MainComparisonTest {

  private static final String MIGRATIONS = "src/main/resources/db/migration/";

  @Test
  void conflictsWhereMainAndTheRunBothChangedFile() {
    MainComparison comparison =
        MainComparison.of(
            Map.of("same", "new", "theirs", "edited", "both", "edited", "added", "theirs"),
            Map.of("same", "old", "theirs", "old", "both", "old"),
            Map.of("same", "new", "theirs", "old", "both", "new", "added", "ours"));

    // "theirs" the run left as it was, so what main has would be overwritten all the same.
    assertThat(comparison.conflicts())
        .containsExactly(
            "added was changed on main", "both was changed on main", "theirs was changed on main");
  }

  @Test
  void leavesWhatOnlyTheRunChanged() {
    MainComparison comparison =
        MainComparison.of(
            Map.of("changed", "old", "removed", "old", "other", "theirs"),
            Map.of("changed", "old", "removed", "old"),
            Map.of("changed", "new", "added", "new"));

    assertThat(comparison.conflicts()).isEmpty();
    assertThat(comparison.deletions()).containsExactly("removed");
  }

  @Test
  void conflictsWhereTheRunRemovedWhatMainChanged() {
    assertThat(
            MainComparison.of(Map.of("removed", "edited"), Map.of("removed", "old"), Map.of())
                .conflicts())
        .containsExactly("removed was changed on main and removed by the run");
  }

  @ParameterizedTest
  @ValueSource(strings = {"README.md", "LICENSE", ".gitignore"})
  void replacesWhatGitHubMadeWithTheRepository(String path) {
    assertThat(
            MainComparison.of(Map.of(path, "github"), Map.of(), Map.of(path, "ours")).conflicts())
        .isEmpty();
  }

  /** PRD-012 AC-002 and FR-002: a new migration has to come after every one on main. */
  @ParameterizedTest
  @CsvSource({
    "V1__theirs.sql, V1__ours.sql, true",
    "V3__theirs.sql, V2__ours.sql, true",
    "V2_1__theirs.sql, V2__ours.sql, true",
    "V2.0__theirs.sql, V2__ours.sql, true",
    "V2__theirs.sql, V3__ours.sql, false",
    "V2__theirs.sql, V10__ours.sql, false"
  })
  void ordersMigrationsAsFlywayDoes(String theirs, String ours, boolean conflicting) {
    MainComparison comparison =
        MainComparison.of(
            Map.of(MIGRATIONS + theirs, "theirs"), Map.of(), Map.of(MIGRATIONS + ours, "ours"));

    assertThat(comparison.conflicts().isEmpty()).isEqualTo(!conflicting);
  }

  @Test
  void keepsMigrationThatMainHasAlready() {
    Map<String, String> files =
        Map.of(MIGRATIONS + "V1__a.sql", "a", MIGRATIONS + "V2__b.sql", "b");

    assertThat(MainComparison.of(files, Map.of(), files).conflicts()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"acme", "acme/a/b", "../etc", "acme/..", "acme/a b", "-acme/repo"})
  void refusesWhatIsNoRepository(String name) {
    assertThatIllegalArgumentException().isThrownBy(() -> RepositoryName.parse(name));
  }
}
