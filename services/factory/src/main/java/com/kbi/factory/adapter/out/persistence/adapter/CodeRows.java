package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.CodeFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.CodeFileKey;
import com.kbi.factory.adapter.out.persistence.entity.CodeVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.VersionKey;
import com.kbi.factory.adapter.out.persistence.repository.CodeFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeVersionRepository;
import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import java.time.Instant;
import java.util.UUID;

/** The rows of one code version, which its stores write the same way. */
record CodeRows(CodeVersionRepository versions, CodeFileRepository files) {

  void save(UUID projectId, UUID runId, int number, NewCodeVersionCommand version, Written by) {
    versions.save(
        new CodeVersionEntity(
            new VersionKey(projectId, number),
            runId,
            version.baseVersion(),
            version.treeDigest().value(),
            String.join("\n", version.libraries()),
            String.join("\n", version.rules()),
            by.at(),
            by.actor()));
    files.saveAll(
        version.changes().stream()
            .map(change ->
                new CodeFileEntity(
                    new CodeFileKey(projectId, number, change.path()),
                    runId,
                    change.text(),
                    by.at(),
                    by.actor()))
            .toList());
  }

  /** When the rows were written, and by whom. */
  record Written(Instant at, String actor) {}
}
