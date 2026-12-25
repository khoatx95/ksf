package com.kbi.sandbox.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LibraryTest {

  @Test
  void readsCoordinatesWithAndWithoutVersions() {
    assertThat(Library.parse("org.demo.tools:thing:1.0"))
        .isEqualTo(new Library("org.demo.tools", "thing", "1.0"));
    assertThat(Library.parse("demo:thing")).isEqualTo(new Library("demo", "thing", null));
  }

  @ParameterizedTest
  @ValueSource(strings = {".demo:thing", "demo.:thing", "org..demo:thing", "..:thing", "demo"})
  void refusesCoordinatesThatNameNoLibrary(String coordinate) {
    assertThatIllegalArgumentException().isThrownBy(() -> Library.parse(coordinate));
  }

  @Test
  void readsGroupsOfManyParts() {
    String group = "a.".repeat(20_000) + "a";

    assertThat(Library.parse(group + ":thing").group()).isEqualTo(group);
  }
}
