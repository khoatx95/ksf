package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.InputVersion;

/** A stored input version and the audit event written with it. */
public record AppendedInput(InputVersion version, AuditEvent event) {}
