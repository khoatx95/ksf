package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.SubmissionError;
import java.util.List;

/** The answer to a submission: stored as a version, or refused with every error found. */
public sealed interface SubmissionOutcome {

  /** A stored spec; the run waits for its design. */
  record SpecStored(int specVersion, List<String> unansweredQuestions)
      implements SubmissionOutcome {

    /** Keeps its own copy of the questions. */
    public SpecStored {
      unansweredQuestions = List.copyOf(unansweredQuestions);
    }
  }

  /** A stored design; the factory goes on with the run. */
  record DesignStored(int designVersion, int specVersion) implements SubmissionOutcome {}

  /** Nothing was stored and the run did not change. */
  record Rejected(List<SubmissionError> errors) implements SubmissionOutcome {

    /** Keeps its own copy of the errors. */
    public Rejected {
      errors = List.copyOf(errors);
    }
  }
}
