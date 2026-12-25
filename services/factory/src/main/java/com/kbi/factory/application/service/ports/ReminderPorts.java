package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ContactStore;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.ReminderStore;

/** What reminding reads and writes. */
public record ReminderPorts(
    ReminderStore reminders, ProjectStore projects, ContactStore contacts) {}
