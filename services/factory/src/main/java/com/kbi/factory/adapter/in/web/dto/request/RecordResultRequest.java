package com.kbi.factory.adapter.in.web.dto.request;

import com.kbi.factory.application.model.command.ResultCommand;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * A merge or CI result to record (PRD-013 FR-007).
 *
 * @param result what happened
 * @param check the check that failed; only with CHECK_FAILED
 * @param attempt what tells this failure from another of the check; only with CHECK_FAILED
 */
public record RecordResultRequest(
    ResultCommand.@NotNull Result result,
    @Size(min = 1, max = 255) @Nullable String check,
    @Size(min = 1, max = 100) @Pattern(regexp = "[A-Za-z0-9._:/#-]+") @Nullable String attempt) {

  /** A failed check is named, with its attempt, and nothing else has either. */
  @AssertTrue(message = "check and attempt belong to CHECK_FAILED, and it needs both")
  public boolean isCheckNamedForFailure() {
    boolean failed = result == ResultCommand.Result.CHECK_FAILED;
    return failed ? check != null && attempt != null : check == null && attempt == null;
  }
}
