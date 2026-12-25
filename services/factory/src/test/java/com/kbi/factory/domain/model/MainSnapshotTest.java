package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MainSnapshotTest {

  private static final String MIGRATION = "src/main/resources/db/migration/V1__a.sql";

  private final MainSnapshot product =
      snapshot(
          file("docs/spec/spec-2.json", "s2"),
          file("docs/spec/spec-10.json", "s10"),
          file("api/openapi.yaml", "contract"),
          file(MIGRATION, "create"),
          file("src/main/resources/db/migration/notes.txt", "notes"),
          file("A.java", "a"));

  @Test
  void isProductWithTheHighestNumberedSpec() {
    assertThat(product.specPath()).contains("docs/spec/spec-10.json");
    assertThat(product.contract()).contains("contract");
    assertThat(product.migrations()).containsExactly(new MigrationFile("V1__a.sql", "create"));
  }

  @Test
  void isNoProductWithoutSpec() {
    MainSnapshot other = snapshot(file("api/openapi.yaml", "contract"), file(MIGRATION, "create"));

    assertThat(other.isProduct()).isFalse();
    assertThat(other.contract()).isEmpty();
    assertThat(other.migrations()).isEmpty();
    assertThat(other.designChanged(Map.of("api/openapi.yaml", "other"))).isFalse();
    assertThat(other.designChanged(product.ids())).isTrue();
  }

  @Test
  void seesChangedContractsAndMigrationsOnly() {
    Map<String, String> code = new java.util.HashMap<>(product.ids());
    code.put("A.java", "other");
    code.put("docs/spec/spec-11.json", "new");
    Map<String, String> migration = new java.util.HashMap<>(product.ids());
    migration.put("src/main/resources/db/migration/V2__b.sql", "new");

    assertThat(product.designChanged(code)).isFalse();
    assertThat(product.designChanged(migration)).isTrue();
  }

  @Test
  void comparesChangedProductsWithWhatMainHolds() {
    MainSnapshot latest =
        snapshot(
            file("docs/spec/spec-2.json", "s2"),
            file("A.java", "newer"),
            file("B.java", "b"),
            file("README.md", "readme"));

    List<SourceFile> base =
        MainSnapshot.startedFrom(
            product,
            latest,
            List.of(new SourceFile("A.java", "a"), new SourceFile("C.java", "c")),
            List.of("B.java", "D.java"));

    assertThat(base)
        .containsExactly(
            new SourceFile("A.java", "newer"),
            new SourceFile("B.java", "b"),
            new SourceFile("C.java", "c"));
  }

  @Test
  void comparesNewProductsWithScaffoldAndMainChanges() {
    MainSnapshot first = snapshot(file("README.md", "readme"), file("pom.xml", "theirs"));
    MainSnapshot latest =
        snapshot(file("README.md", "readme"), file("pom.xml", "theirs"), file("NOTES", "n"));

    List<SourceFile> base =
        MainSnapshot.startedFrom(
            first, latest, List.of(new SourceFile("pom.xml", "starter")), List.of("README.md"));

    assertThat(base)
        .containsExactly(new SourceFile("NOTES", "n"), new SourceFile("pom.xml", "starter"));
  }

  private static MainSnapshot snapshot(MainSnapshot.MainFile... files) {
    return new MainSnapshot("commit", List.of(files));
  }

  private static MainSnapshot.MainFile file(String path, String text) {
    return new MainSnapshot.MainFile(path, "id-" + text, text);
  }
}
