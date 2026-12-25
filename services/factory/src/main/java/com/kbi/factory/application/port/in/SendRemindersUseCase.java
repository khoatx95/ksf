package com.kbi.factory.application.port.in;

/** Reminds the responsible people of waiting runs (PRD-011 FR-006). */
public interface SendRemindersUseCase {

  /** How many reminders were made. */
  int remind();
}
