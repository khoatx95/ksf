package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import org.jspecify.annotations.Nullable;

/** Reads a source. */
public interface ReadSourceUseCase {

  /** The current version of the source, or the given one. */
  Source read(Caller caller, SourceName name, @Nullable Integer version);
}
