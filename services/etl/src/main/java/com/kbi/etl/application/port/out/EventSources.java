package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.util.List;
import java.util.Optional;

/** The sources that send events, at most a few seconds old: every request asks for one. */
public interface EventSources {

  /** The current version of a source. */
  Optional<Source> find(SourceName name);

  /** The current versions of the sources of a type that are enabled. */
  List<Source> enabled(SourceType type);
}
