package com.kbi.etl.adapter.out.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.StringNode;

class YamlDaysTest {

  @ParameterizedTest
  @ValueSource(strings = {"2026-12-31", "2026-12-31T00:00:00Z", "2026-12-31T00:00:00.000Z"})
  @DisplayName("A day is read with and without quotes")
  void readsDay(String text) {
    assertThat(YamlDays.day(StringNode.valueOf(text))).isEqualTo(LocalDate.of(2026, 12, 31));
  }
}
