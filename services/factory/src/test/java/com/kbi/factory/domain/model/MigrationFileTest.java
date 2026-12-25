package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class MigrationFileTest {

  private static final MigrationFile FIRST = new MigrationFile("V1__a.sql", "create a");
  private static final MigrationFile SECOND = new MigrationFile("V2__b.sql", "create b");

  @Test
  void takesTheExistingMigrationsWithLaterOnes() {
    MigrationFile third = new MigrationFile("V3__c.sql", "create c");

    assertThat(MigrationFile.changeProblems(List.of(FIRST, SECOND), List.of(FIRST, SECOND, third)))
        .isEmpty();
    assertThat(MigrationFile.added(List.of(FIRST, SECOND), List.of(FIRST, SECOND, third)))
        .containsExactly(third);
  }

  @Test
  void refusesChangedMissingAndEarlierOnes() {
    List<SubmissionError> problems =
        MigrationFile.changeProblems(
            List.of(FIRST, SECOND),
            List.of(
                new MigrationFile("V1__a.sql", "create other"),
                new MigrationFile("V1_5__late.sql", "create late")));

    assertThat(problems)
        .extracting(SubmissionError::location)
        .containsExactly(
            "db/migration/V1__a.sql", "db/migration/V2__b.sql", "db/migration/V1_5__late.sql");
  }
}
