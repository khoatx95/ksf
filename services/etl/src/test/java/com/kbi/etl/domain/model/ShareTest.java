package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PRD-026 FR-005, FR-006: what a share must say")
class ShareTest {

  private static final LocalDate START = LocalDate.parse("2026-01-01");

  private static Share share(String name, String purpose, LocalDate end) {
    return new Share(
        name, "partner", Set.of(new DatasetName("orders-by-day")), purpose, "@me", START, end);
  }

  @Test
  @DisplayName("NFR-003: a share lasts from its first day to the day before its last")
  void lastsForItsDays() {
    Share share = share("orders", "Reports", START.plusDays(365));

    assertThat(share.isActive(START.minusDays(1))).isFalse();
    assertThat(share.isActive(START)).isTrue();
    assertThat(share.isActive(START.plusDays(364))).isTrue();
    assertThat(share.isActive(START.plusDays(365))).isFalse();
  }

  @Test
  @DisplayName("NFR-003, AC-004: a share of more than 365 days or without a purpose is refused")
  void refusesOthers() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> share("orders", "Reports", START.plusDays(366)))
        .withMessageContaining("365 days");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> share("orders", "Reports", START))
        .withMessageContaining("365 days");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> share("orders", " ", START.plusDays(1)))
        .withMessageContaining("purpose");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> share("Orders", "Reports", START.plusDays(1)))
        .withMessageContaining("names");
  }
}
