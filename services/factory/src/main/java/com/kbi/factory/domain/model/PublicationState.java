package com.kbi.factory.domain.model;

/** How far publishing a run got (PRD-012). */
public enum PublicationState {
  /** A commit was made and the pull request is not confirmed yet. */
  PUBLISHING,
  /** The pull request holds the approved content. */
  PUBLISHED,
  /** The content conflicts with {@code main}; the run went back to the agent. */
  CONFLICTED,
  /** A person has to act before publishing can go on. */
  BLOCKED
}
