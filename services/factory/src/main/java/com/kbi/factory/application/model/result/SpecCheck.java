package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.SpecOutline;
import com.kbi.factory.domain.model.SubmissionError;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What the shape check of a spec found: its errors, or its outline when it has none. */
public record SpecCheck(List<SubmissionError> errors, @Nullable SpecOutline outline) {

  /** Keeps its own copy of the errors. */
  public SpecCheck {
    errors = List.copyOf(errors);
  }
}
