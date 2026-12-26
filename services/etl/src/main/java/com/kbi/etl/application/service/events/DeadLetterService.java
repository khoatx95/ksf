package com.kbi.etl.application.service.events;

import com.kbi.etl.application.model.command.ReplayCommand;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.DeadLetter;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.ReplayOutcome;
import com.kbi.etl.application.model.result.ReplayOutcome.Status;
import com.kbi.etl.application.model.result.ReplayedLetter;
import com.kbi.etl.application.port.in.ReadDeadLettersUseCase;
import com.kbi.etl.application.port.in.ReplayDeadLettersUseCase;
import com.kbi.etl.application.service.AuditTrail;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.DeadLetterPorts;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.domain.exception.InvalidCursorException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.EventSettings;
import com.kbi.etl.domain.model.Replay;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Reads and replays dead letters (PRD-019 FR-007). */
public final class DeadLetterService implements ReadDeadLettersUseCase, ReplayDeadLettersUseCase {

  private final DeadLetterPorts ports;
  private final RawEvents events;
  private final AuditTrail audit;

  /** Sends replayed events to the raw topics, as if their sender sent them again. */
  public DeadLetterService(DeadLetterPorts ports, EventPorts events, AuditPorts audit) {
    this.ports = ports;
    this.events = new RawEvents(events, audit.clock());
    this.audit = new AuditTrail(audit);
  }

  @Override
  public Page<ReplayedLetter> list(Caller caller, DatasetName dataset, PageQuery page) {
    caller.require(Role.OPERATOR);
    known(dataset);
    List<ReplayedLetter> found =
        ports.letters().before(dataset, offset(page.after()), page.limit() + 1).stream()
            .map(this::withReplay)
            .toList();
    return Page.of(found, page.limit(), entry -> Long.toString(entry.letter().offset()));
  }

  private static @Nullable Long offset(@Nullable String after) {
    try {
      return after == null ? null : Long.valueOf(after);
    } catch (NumberFormatException e) {
      throw new InvalidCursorException(e);
    }
  }

  private void known(DatasetName dataset) {
    if (!ports.contract().has(EventTopic.dead(dataset))) {
      throw new ResourceNotFoundException("Dataset");
    }
  }

  private ReplayedLetter withReplay(DeadLetter letter) {
    return new ReplayedLetter(letter, ports.replays().find(letter).orElse(null));
  }

  @Override
  public ReplayedLetter read(Caller caller, DatasetName dataset, long offset) {
    caller.require(Role.OPERATOR);
    known(dataset);
    return ports
        .letters()
        .find(dataset, offset)
        .map(this::withReplay)
        .orElseThrow(() -> new ResourceNotFoundException("Dead letter"));
  }

  @Override
  public List<ReplayOutcome> replay(
      Caller caller, DatasetName dataset, List<ReplayCommand> letters) {
    caller.require(Role.OPERATOR);
    known(dataset);
    return letters.stream()
        .map(command -> new ReplayOutcome(command.offset(), replay(caller, dataset, command)))
        .toList();
  }

  private Status replay(Caller caller, DatasetName dataset, ReplayCommand command) {
    Optional<DeadLetter> found = ports.letters().find(dataset, command.offset());
    if (found.isEmpty()) {
      return Status.NOT_FOUND;
    }
    DeadLetter letter = found.get();
    String body = command.event() == null ? letter.body() : command.event();
    Optional<Source> source =
        Optional.ofNullable(letter.source())
            .filter(SourceName::isValid)
            .flatMap(name -> ports.sources().find(new SourceName(name)));
    if (body == null || source.isEmpty()) {
      return Status.NOT_REPLAYABLE;
    }
    return send(caller, letter, source.get(), command, body);
  }

  private Status send(
      Caller caller, DeadLetter letter, Source source, ReplayCommand command, String body) {
    Instant now = audit.now();
    AuditEvent event =
        audit.event(
            caller.subject(),
            command.event() == null
                ? AuditAction.DEAD_LETTER_REPLAYED
                : AuditAction.DEAD_LETTER_CORRECTED,
            "dead-letters/" + letter.dataset().value() + "/" + letter.offset(),
            now);
    Replay replay =
        new Replay(letter.dataset(), letter.offset(), letter.failedAt(), caller.subject(), now);
    // The ID lets the processor drop the event if it is sent twice after all.
    String id =
        letter.eventId() == null
            ? "dead-letter-" + letter.sourcePartition() + "-" + letter.sourceOffset()
            : letter.eventId();
    EventSettings settings = EventSettings.of(source.definition());
    if (!ports
        .replays()
        .record(replay, event, () -> events.store(source, settings, List.of(body), id))) {
      return Status.ALREADY_REPLAYED;
    }
    audit.published(event);
    return Status.REPLAYED;
  }
}
