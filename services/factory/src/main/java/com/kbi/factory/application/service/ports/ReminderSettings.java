package com.kbi.factory.application.service.ports;

import java.net.URI;
import java.time.Duration;

/**
 * When people are reminded of waiting runs (PRD-011 NFR-001).
 *
 * @param after how long a run waits before its first reminder
 * @param every the time between reminders
 * @param console where the console is, for the link in a mail
 */
public record ReminderSettings(Duration after, Duration every, URI console) {}
