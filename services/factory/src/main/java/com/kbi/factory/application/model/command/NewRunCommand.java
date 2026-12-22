package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunTransition;

/** A started run to store, with the history entry of its start and the most a project may have. */
public record NewRunCommand(Run run, RunTransition transition, int maxActiveRuns) {}
