package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.DueReminder;
import com.kbi.factory.application.model.result.MailMessage;
import com.kbi.factory.application.port.in.ListRemindersUseCase;
import com.kbi.factory.application.port.in.RememberContactUseCase;
import com.kbi.factory.application.port.in.SendRemindersUseCase;
import com.kbi.factory.application.service.ports.ReminderPorts;
import com.kbi.factory.application.service.ports.ReminderSettings;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.Reminder;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunState;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Reminds the responsible people of runs that wait for them (PRD-011 FR-006): the approvers of a
 * run that waits for approval, and every member of a paused one. A reminder shows in the console
 * and goes by mail; the mail waits in the outbox, so a mail server that is down changes nothing
 * else.
 */
public final class ReminderService
    implements SendRemindersUseCase, ListRemindersUseCase, RememberContactUseCase {

  /** At most this many runs in one pass, and reminders in one list. */
  private static final int MOST = 100;

  /** The longest address a mail server takes. */
  private static final int MAX_EMAIL = 254;

  private final ReminderPorts ports;
  private final ReminderSettings settings;
  private final Clock clock;

  /** Wires the use cases to their ports. */
  public ReminderService(ReminderPorts ports, ReminderSettings settings, Clock clock) {
    this.ports = ports;
    this.settings = settings;
    this.clock = clock;
  }

  @Override
  public int remind() {
    Instant now = now();
    int made = 0;
    for (DueReminder due :
        ports.reminders().due(now.minus(settings.after()), now.minus(settings.every()), MOST)) {
      if (add(due, now)) {
        made++;
      }
    }
    return made;
  }

  @Override
  public List<Reminder> reminders(Caller caller) {
    return ports.reminders().open(caller.subject(), MOST);
  }

  @Override
  public void remember(Caller caller, String email) {
    // A line break in an address would add headers to a mail.
    if (email.length() <= MAX_EMAIL && email.chars().noneMatch(Character::isWhitespace)) {
      ports.contacts().remember(caller.subject(), email, now());
    }
  }

  private boolean add(DueReminder due, Instant now) {
    Run run = due.run();
    Project project = ports.projects().find(run.projectId()).orElseThrow();
    Reminder reminder =
        new Reminder(
            UUID.randomUUID(),
            run.projectId(),
            run.id(),
            run.number(),
            run.version(),
            run.state(),
            due.sent() + 1,
            run.updatedAt(),
            now);
    List<MailMessage> mails =
        ports.contacts().emails(responsible(project, run.state())).stream()
            .map(email -> mail(email, project, run))
            .toList();
    return ports.reminders().add(reminder, mails);
  }

  private static Set<String> responsible(Project project, RunState state) {
    return state == RunState.WAITING_FOR_APPROVAL
        ? project.approvers()
        : project.members().stream().map(Member::subject).collect(Collectors.toSet());
  }

  private MailMessage mail(String email, Project project, Run run) {
    String what = run.state() == RunState.WAITING_FOR_APPROVAL ? "waits for approval" : "is paused";
    String subject = "Run " + run.number() + " of " + project.name().value() + " " + what;
    String link =
        settings.console().resolve("/console/")
            + "#/projects/"
            + project.id().value()
            + "/runs/"
            + run.id().value();
    return new MailMessage(
        email, subject, subject + " since " + run.updatedAt() + ".\n\n" + link + "\n");
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }
}
