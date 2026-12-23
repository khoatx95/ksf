package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.domain.exception.ActiveRunLimitException;
import com.kbi.factory.domain.exception.ClaimNotHeldException;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.exception.InputVersionNotFoundException;
import com.kbi.factory.domain.exception.InvalidProblemReportException;
import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.ProjectFileNotFoundException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.exception.RequestIdReusedException;
import com.kbi.factory.domain.exception.RunClaimedException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What an agent is told when a call fails: a stable code and a sentence, never an internal. */
final class ToolFailures {

  private static final Logger LOG = LoggerFactory.getLogger(ToolFailures.class);

  private static final Map<Class<? extends RuntimeException>, String> KNOWN =
      Map.ofEntries(
          Map.entry(
              InvalidProblemReportException.class,
              "INVALID_ARGUMENT: description must have 1 to 4000 characters"),
          Map.entry(ProjectNotFoundException.class, "PROJECT_NOT_FOUND: Project not found"),
          Map.entry(
              OperationNotPermittedException.class, "NOT_PERMITTED: Your role does not allow this"),
          Map.entry(RunNotFoundException.class, "RUN_NOT_FOUND: Run not found"),
          Map.entry(
              InputVersionNotFoundException.class,
              "INPUT_VERSION_NOT_FOUND: Input version not found"),
          Map.entry(
              ProjectFileNotFoundException.class, "FILE_NOT_FOUND: The project has no such file"),
          Map.entry(
              ClaimNotHeldException.class,
              "CLAIM_NOT_HELD: You hold no current claim on this run; call get_task"),
          Map.entry(
              InvalidRunTransitionException.class,
              "RUN_STATE_CONFLICT: The run is in no state that allows this"),
          Map.entry(
              ConcurrentRunChangeException.class, "CONCURRENT_CHANGE: The run changed; try again"),
          Map.entry(
              ContentTooLargeException.class,
              "SUBMISSION_TOO_LARGE: The submission is above the size limit"),
          Map.entry(
              RequestIdReusedException.class,
              "REQUEST_ID_REUSED: This requestId stored something else; use a new one"),
          Map.entry(
              ActiveRunLimitException.class,
              "ACTIVE_RUN_LIMIT: The project has as many unfinished runs as it may have"));

  private ToolFailures() {}

  static String describe(String operation, RuntimeException failure) {
    if (failure instanceof InvalidToolArgumentException invalid) {
      return "INVALID_ARGUMENT: " + invalid.getMessage();
    }
    if (failure instanceof RunClaimedException claimed) {
      return "RUN_CLAIMED: Another agent holds this run until "
          + claimed.expiresAt()
          + " or longer; present your claimId, wait, or ask a person to release it";
    }
    if (failure instanceof RejectedSubmissionException rejected) {
      return "SUBMISSION_REJECTED: Nothing was stored. Correct every error and submit again with a"
          + " new requestId. "
          + rejected.getMessage();
    }
    String known = KNOWN.get(failure.getClass());
    return known == null ? internal(operation, failure) : known;
  }

  private static String internal(String operation, RuntimeException failure) {
    LOG.atError().addKeyValue("mcp.operation", operation).setCause(failure).log("MCP call failed");
    return "INTERNAL_ERROR: The factory could not answer; try again later";
  }
}
