package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.AuditEvent;
import org.jspecify.annotations.Nullable;

/**
 * What is written with a new code version: its audit event, and when the factory builds the
 * version, the change that hands the run over to it, which carries the same event.
 */
public record CodeRecordCommand(AuditEvent event, @Nullable RunChangeCommand handover) {}
