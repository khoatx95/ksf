package com.kbi.factory.application.port.in;

/** Removes challenges nobody can use any more. */
public interface PurgeExpiredChallengesUseCase {

  /** Deletes the expired ones; returns how many. */
  int purgeChallenges();
}
