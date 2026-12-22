package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.AppendInputCommand;
import com.kbi.factory.application.model.result.AppendedInput;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.ProjectId;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;

/** Stores input versions. A version is written with its audit event, or not at all. */
public interface InputStore {

  /**
   * Saves the input under the project's next version number; {@code audit} builds the event of that
   * number.
   */
  AppendedInput append(AppendInputCommand input, IntFunction<AuditEvent> audit);

  /** The version with its content, if the project has it. */
  Optional<InputContent> find(ProjectId projectId, int number);

  /** At most {@code limit} versions of the project after a number, in number order. */
  List<InputVersion> list(ProjectId projectId, int afterNumber, int limit);
}
