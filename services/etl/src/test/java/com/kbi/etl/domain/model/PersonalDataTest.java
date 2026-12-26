package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Masking of text (PRD-017 FR-008). */
class PersonalDataTest {

  @ParameterizedTest
  @CsvSource({
    "cc @octo-cat please, cc [mention] please",
    "(@octocat), ([mention])",
    "@org/team-a look, [mention] look",
    "mail jane.doe+x@mail.example.com now, mail [email] now",
    "=jane@example.com;, =[email];",
    "a@b.co and @c, [email] and [mention]",
    "use foo@1.2.3, use [email]",
    "path/@scope stays, path/@scope stays",
    "nothing here @ all, nothing here @ all",
  })
  void masksMentionsAndAddresses(String text, String masked) {
    assertThat(PersonalData.mask(text)).isEqualTo(masked);
  }

  @Test
  @Timeout(2)
  void takesLinearTimeOnHostileText() {
    assertThat(PersonalData.mask("a".repeat(5_000_000) + "@")).hasSize(5_000_001);
    assertThat(PersonalData.mask("@".repeat(200_000))).hasSize(200_000);
    assertThat(PersonalData.mask("a@" + "b.".repeat(100_000))).isNotEmpty();
  }
}
