package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.application.model.result.SpecCheck;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.SubmissionError;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks submissions: a spec against its JSON Schema, a contract against the OpenAPI meta-schema
 * and migrations against the PostgreSQL grammar.
 */
public final class SchemaSubmissionChecker implements SubmissionChecker {

  private final SpecSchemaCheck specs = new SpecSchemaCheck();
  private final OpenApiContractCheck contracts = new OpenApiContractCheck();
  private final PostgreSqlCheck migrations = new PostgreSqlCheck();

  @Override
  public SpecCheck checkSpec(String spec) {
    return specs.check(spec);
  }

  @Override
  public List<SubmissionError> checkDesign(DesignDocument design) {
    List<SubmissionError> errors = new ArrayList<>(contracts.check(design.openApi()));
    errors.addAll(migrations.check(design.migrations()));
    return errors;
  }

  @Override
  public List<SubmissionError> checkAdditive(List<MigrationFile> added) {
    return migrations.checkAdditive(added);
  }

  @Override
  public String specSchema() {
    return specs.schema();
  }
}
