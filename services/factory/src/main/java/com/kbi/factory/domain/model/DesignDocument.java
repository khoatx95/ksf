package com.kbi.factory.domain.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A submitted design: the API contract and the migrations of the database schema. */
public record DesignDocument(String openApi, List<MigrationFile> migrations) {

  /** Where the files of a design keep the contract. */
  public static final String CONTRACT_PATH = "openapi.yaml";

  /** Keeps its own copy of the migrations. */
  public DesignDocument {
    migrations = List.copyOf(migrations);
  }

  /**
   * The migrations this design has under the same name as {@code earlier} but with other content: a
   * database that ran the earlier one does not take the new text.
   */
  public List<BreakingChange> changedMigrations(DesignDocument earlier) {
    Map<String, String> before = new HashMap<>();
    earlier.migrations().forEach(file -> before.put(file.name(), file.sql()));
    return migrations.stream()
        .filter(file -> !before.getOrDefault(file.name(), file.sql()).equals(file.sql()))
        .map(file -> new BreakingChange(file.path(), "An existing migration was changed"))
        .toList();
  }
}
