package com.kbi.etl.application.model.identity;

import com.kbi.etl.domain.model.DatasetName;
import java.util.Set;

/** An application that reads published data, with the scopes of its token (PRD-024 FR-001). */
public record DataClient(String name, Set<String> scopes) {

  private static final String DATASET = "dataset:";

  /** Copies the scopes. */
  public DataClient {
    scopes = Set.copyOf(scopes);
  }

  /** Whether it may know that the dataset exists. */
  public boolean mayRead(DatasetName dataset) {
    return scopes.contains(DATASET + dataset.value());
  }

  /** Whether it may also see the restricted columns of it. */
  public boolean mayReadRestricted(DatasetName dataset) {
    return scopes.contains(DATASET + dataset.value() + ":restricted");
  }
}
