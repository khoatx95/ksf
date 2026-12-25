package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Reminder;
import java.util.List;

/** The reminders a person sees in the console (PRD-011 FR-006). */
public interface ListRemindersUseCase {

  /** The open reminders of the caller, newest first. */
  List<Reminder> reminders(Caller caller);
}
