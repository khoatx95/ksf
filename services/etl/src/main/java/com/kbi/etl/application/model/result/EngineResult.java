package com.kbi.etl.application.model.result;

import java.util.List;
import java.util.Map;

/** What an engine did: the lists as rows of text, and the files it wrote. */
public record EngineResult(Map<String, List<List<String>>> lists, List<DataFile> files) {

  /** Copies the content. */
  public EngineResult {
    lists = Map.copyOf(lists);
    files = List.copyOf(files);
  }
}
