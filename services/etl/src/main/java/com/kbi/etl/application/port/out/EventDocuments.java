package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.EventFields;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Reads as little of an event as is needed; its text is never written again. */
public interface EventDocuments {

  /** The events of a batch, each exactly as it was sent; refuses anything but a list of objects. */
  List<String> split(String batch);

  /** The values at the places; absent when the event has none or is no JSON. */
  EventFields read(String event, @Nullable String keyPointer, String idPointer);
}
