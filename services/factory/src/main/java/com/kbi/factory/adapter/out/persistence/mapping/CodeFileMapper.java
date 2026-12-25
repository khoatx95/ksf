package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.CodeFileEntity;
import com.kbi.factory.domain.model.FileChange;
import java.util.List;

/** Maps the stored files of code versions to changes. */
public final class CodeFileMapper {

  private CodeFileMapper() {}

  /** The change of a row. */
  public static FileChange toChange(CodeFileEntity row) {
    return new FileChange(row.getId().filePath(), row.getFileText());
  }

  /** The changes that versions after {@code floor} made: those of a run's current design. */
  public static List<FileChange> toChangesAfter(int floor, List<CodeFileEntity> rows) {
    return rows.stream()
        .filter(row -> row.getId().versionNumber() > floor)
        .map(CodeFileMapper::toChange)
        .toList();
  }
}
