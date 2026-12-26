package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;

/**
 * A clean event on its way into the warehouse.
 *
 * @param time when it was received, which tells apart repetitions of a sender
 * @param data the event itself as JSON, without its envelope
 */
public record WarehouseEvent(
    DatasetName dataset, String source, String eventId, Instant time, String data) {}
