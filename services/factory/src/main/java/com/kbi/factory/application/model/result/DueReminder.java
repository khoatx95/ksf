package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Run;

/** A waiting run that is due a reminder, and how many it had in this wait. */
public record DueReminder(Run run, int sent) {}
