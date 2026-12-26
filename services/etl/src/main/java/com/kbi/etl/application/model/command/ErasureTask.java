package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.Person;
import java.time.Instant;

/**
 * Whom to erase, and what was done for the request so far.
 *
 * @param at when the search for the person began
 */
public record ErasureTask(ErasureRequest request, Person person, Instant at) {}
