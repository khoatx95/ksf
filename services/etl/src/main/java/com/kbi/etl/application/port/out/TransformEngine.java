package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.domain.model.ColumnType;

/** Runs SQL over the files of the lake. Engines differ in a few words of their SQL. */
public interface TransformEngine {

  /** The name by which the configuration chooses it. */
  String name();

  /** The name of a column in quotes. */
  String quoted(String column);

  /** The field of a JSON document as text; objects and lists as JSON. */
  String field(String document, String field);

  /** The name of the type. */
  String type(ColumnType type);

  /** The time as whole seconds since 1970. */
  String seconds(String time);

  /** Runs the job; its files are durable when this returns, and no table has them yet. */
  EngineResult run(EngineJob job);
}
