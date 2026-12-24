package com.kbi.factory.domain.model;

/** What one passkey confirmation is for: this decision on this exact content of this run. */
public record DecisionBinding(RunId runId, Decision decision, ContentDigest digest) {

  /** The binding as text; equal bindings and only those give equal text. */
  public String canonical() {
    return runId.value() + "\n" + decision.name() + "\n" + digest.value();
  }
}
