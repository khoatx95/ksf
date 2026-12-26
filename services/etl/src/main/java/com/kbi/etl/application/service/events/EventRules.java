package com.kbi.etl.application.service.events;

import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.port.out.EventFormats;
import com.kbi.etl.application.port.out.EventFormats.EventDocument;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.domain.exception.InvalidEventException;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** What every event of a dataset has to meet. */
public final class EventRules {

  private final EventDataset dataset;
  private final EventFormats formats;
  private final Function<String, List<String>> check;

  /** The rules of the dataset, with its schema. */
  public EventRules(EventDataset dataset, EventFormats formats, RecordChecks checks) {
    this.dataset = dataset;
    this.formats = formats;
    this.check = checks.of(dataset.schema());
  }

  /** The dataset. */
  public EventDataset dataset() {
    return dataset;
  }

  /** Reads an event; one that breaks a rule is refused with its code. */
  public EventDocument read(@Nullable String key, @Nullable String body) {
    if (body == null) {
      throw new InvalidEventException("NOT_TEXT", "The event is not UTF-8", null);
    }
    EventDocument document = formats.read(body, dataset);
    List<String> violations = check.apply(body);
    if (violations.isEmpty()) {
      violations = document.invalidTimes();
    }
    if (!violations.isEmpty()) {
      throw new InvalidEventException("SCHEMA_VIOLATED", String.join("; ", violations), null);
    }
    if (dataset.isReference() && key == null) {
      throw new InvalidEventException(
          "NO_KEY", "A record of a reference dataset needs a key", null);
    }
    return document;
  }
}
