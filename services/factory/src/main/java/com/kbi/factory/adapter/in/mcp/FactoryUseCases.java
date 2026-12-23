package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.port.in.GetRunUseCase;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.ReadProjectFilesUseCase;
import com.kbi.factory.application.port.in.ReadRunHistoryUseCase;
import com.kbi.factory.application.port.in.RenewClaimsUseCase;
import com.kbi.factory.application.port.in.ReportProblemUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;

/** The use cases an agent's calls reach: none of them approves or publishes (PRD-004 FR-009). */
public record FactoryUseCases(
    StartRunUseCase startRun,
    GetTaskUseCase getTask,
    ReadProjectFilesUseCase readFiles,
    GetRunUseCase getRun,
    ReadRunHistoryUseCase readHistory,
    ReportProblemUseCase reportProblem,
    RenewClaimsUseCase renewClaims) {}
