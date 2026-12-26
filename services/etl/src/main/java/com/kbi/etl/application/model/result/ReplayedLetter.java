package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.Replay;
import org.jspecify.annotations.Nullable;

/** A dead letter and its replay, if there was one. */
public record ReplayedLetter(DeadLetter letter, @Nullable Replay replay) {}
