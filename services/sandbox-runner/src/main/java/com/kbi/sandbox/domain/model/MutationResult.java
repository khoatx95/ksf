package com.kbi.sandbox.domain.model;

import java.util.List;

/** How the mutation testing ended and what it measured for each rule. */
public record MutationResult(PhaseResult phase, List<RuleMutants> rules) {

  /** Keeps its own copy. */
  public MutationResult {
    rules = List.copyOf(rules);
  }
}
