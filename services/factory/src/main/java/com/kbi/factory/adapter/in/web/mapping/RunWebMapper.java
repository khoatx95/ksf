package com.kbi.factory.adapter.in.web.mapping;

import com.kbi.factory.adapter.in.web.dto.response.RunHistoryResponse;
import com.kbi.factory.adapter.in.web.dto.response.RunPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.RunResponse;
import com.kbi.factory.adapter.in.web.dto.response.RunTransitionResponse;
import com.kbi.factory.application.model.result.RunHistoryPage;
import com.kbi.factory.application.model.result.RunPage;
import com.kbi.factory.domain.model.Run;
import java.util.Optional;

/** Maps results about runs to response bodies and reads their cursors. */
public final class RunWebMapper {

  private RunWebMapper() {}

  /** The number in the cursor; empty when it is not a cursor. */
  public static Optional<Integer> toNumber(String cursor) {
    return CursorCodec.decode(cursor)
        .filter(text -> text.matches("[1-9][0-9]{0,8}"))
        .map(Integer::valueOf);
  }

  /** The response body of a result. */
  public static RunResponse toResponse(Run run) {
    return new RunResponse(
        run.id().value(),
        run.number(),
        run.inputVersion(),
        run.state().name(),
        run.startedBy(),
        run.createdAt(),
        run.updatedAt());
  }

  /** The response body of a result. */
  public static RunPageResponse toResponse(RunPage page) {
    Integer next = page.nextBeforeNumber();
    return new RunPageResponse(
        page.items().stream().map(RunWebMapper::toResponse).toList(),
        next == null ? null : CursorCodec.encode(next.toString()));
  }

  /** The response body of a result. */
  public static RunHistoryResponse toResponse(RunHistoryPage page) {
    Long next = page.nextAfterNumber();
    return new RunHistoryResponse(
        page.items().stream()
            .map(entry ->
                new RunTransitionResponse(
                    entry.number(),
                    entry.from().name(),
                    entry.event().name(),
                    entry.to().name(),
                    entry.actor(),
                    entry.occurredAt(),
                    entry.note()))
            .toList(),
        next == null ? null : CursorCodec.encode(next.toString()));
  }
}
