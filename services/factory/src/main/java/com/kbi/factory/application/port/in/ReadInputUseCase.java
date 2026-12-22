package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.domain.model.ProjectId;

/** Reads one input version of a project the caller belongs to. */
public interface ReadInputUseCase {

  /** The version with its content, byte for byte as submitted. */
  InputContent read(Caller caller, ProjectId projectId, int number);
}
