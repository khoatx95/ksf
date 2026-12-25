package com.kbi.factory.application.model.result;

/** What the Git host did with the request to run a failed check again. */
public enum RerunOutcome {
  /** It runs again. */
  ASKED,
  /** Not now, for example while other jobs of the same workflow still run; ask again later. */
  LATER,
  /** The host does not let the factory run this check again; a person has to. */
  NOT_POSSIBLE
}
