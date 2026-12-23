package com.kbi.factory.domain.model;

import java.util.List;

/** A submitted design: the API contract and the migrations of the database schema. */
public record DesignDocument(String openApi, List<MigrationFile> migrations) {

  /** Where the files of a design keep the contract. */
  public static final String CONTRACT_PATH = "openapi.yaml";

  /** Keeps its own copy of the migrations. */
  public DesignDocument {
    migrations = List.copyOf(migrations);
  }
}
