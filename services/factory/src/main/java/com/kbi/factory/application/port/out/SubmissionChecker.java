package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.SpecCheck;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.SubmissionError;
import java.util.List;

/** Checks the form of submissions as they arrive (PRD-005 FR-003). Nothing is executed. */
public interface SubmissionChecker {

  /** Checks a spec given as JSON. */
  SpecCheck checkSpec(String spec);

  /** Every error of the contract and of the migrations' SQL. */
  List<SubmissionError> checkDesign(DesignDocument design);

  /** The JSON Schema a spec must meet, for agents to read. */
  String specSchema();

  /**
   * What the new migrations of a product do besides adding (PRD-014 FR-004): a statement that
   * drops, renames or changes what is there is refused.
   */
  List<SubmissionError> checkAdditive(List<MigrationFile> migrations);
}
