package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.SubmissionError;
import java.util.List;

/** What became of a submission of code or of one of its parts (PRD-008). */
public sealed interface CodeOutcome {

  /** A code version holds the change; {@code rules} are the ones its tests name. */
  record Stored(int codeVersion, List<String> rules) implements CodeOutcome {
    /** Keeps its own copy. */
    public Stored {
      rules = List.copyOf(rules);
    }
  }

  /** The part is kept; the change has no effect until the missing ones arrive. */
  record Incomplete(List<Integer> missingParts) implements CodeOutcome {
    /** Keeps its own copy. */
    public Incomplete {
      missingParts = List.copyOf(missingParts);
    }
  }

  /** Nothing was stored. */
  record Refused(List<SubmissionError> errors) implements CodeOutcome {
    /** Keeps its own copy. */
    public Refused {
      errors = List.copyOf(errors);
    }
  }
}
