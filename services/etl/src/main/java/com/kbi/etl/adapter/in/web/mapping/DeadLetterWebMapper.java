package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.request.ReplayRequest;
import com.kbi.etl.adapter.in.web.dto.response.DeadLetterDetailsResponse;
import com.kbi.etl.adapter.in.web.dto.response.DeadLetterResponse;
import com.kbi.etl.adapter.in.web.dto.response.ReplayResponse;
import com.kbi.etl.application.model.command.ReplayCommand;
import com.kbi.etl.application.model.result.DeadLetter;
import com.kbi.etl.application.model.result.ReplayOutcome;
import com.kbi.etl.application.model.result.ReplayedLetter;
import com.kbi.etl.domain.model.Replay;
import java.util.List;
import tools.jackson.databind.node.ObjectNode;

/** Shows dead letters as the API does. */
public final class DeadLetterWebMapper {

  private DeadLetterWebMapper() {}

  /** One entry of the list. */
  public static DeadLetterResponse toResponse(ReplayedLetter entry) {
    DeadLetter letter = entry.letter();
    Replay replay = entry.replay();
    return new DeadLetterResponse(
        letter.offset(),
        letter.failedAt(),
        letter.code(),
        letter.message(),
        letter.source(),
        letter.eventId(),
        letter.sourcePartition(),
        letter.sourceOffset(),
        letter.schemaVersion(),
        replay == null ? null : replay.replayedAt(),
        replay == null ? null : replay.replayedBy());
  }

  /** One letter with its event. */
  public static DeadLetterDetailsResponse toDetails(ReplayedLetter entry) {
    return new DeadLetterDetailsResponse(toResponse(entry), entry.letter().body());
  }

  /** The letters to replay. */
  public static List<ReplayCommand> toCommands(ReplayRequest request) {
    return request.letters().stream()
        .map(letter -> {
          ObjectNode event = letter.event();
          return new ReplayCommand(letter.offset(), event == null ? null : event.toString());
        })
        .toList();
  }

  /** What became of them. */
  public static ReplayResponse toResult(List<ReplayOutcome> outcomes) {
    return new ReplayResponse(
        outcomes.stream()
            .map(outcome -> new ReplayResponse.Outcome(outcome.offset(), outcome.status()))
            .toList());
  }
}
