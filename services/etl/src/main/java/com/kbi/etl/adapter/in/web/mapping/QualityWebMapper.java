package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.response.ErasureResponse;
import com.kbi.etl.adapter.in.web.dto.response.QualityResultResponse;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.QualityRule;
import java.time.Instant;

/** Shows quality results and requests to erase a person as the API does. */
public final class QualityWebMapper {

  private static final String FRESH = RuleResult.name(QualityRule.Kind.FRESH);

  private QualityWebMapper() {}

  /** One result; {@code isMet} is how it is at the moment. */
  public static QualityResultResponse toResponse(RuleResult result, boolean isMet) {
    boolean isTime = result.rule().equals(FRESH);
    return new QualityResultResponse(
        result.dataset().value(),
        result.rule(),
        result.severity().name(),
        isMet,
        isTime ? null : result.measured(),
        isTime ? Instant.ofEpochSecond(result.measured()) : null,
        result.limit(),
        result.checkedAt());
  }

  /** One request. */
  public static ErasureResponse toResponse(ErasureRequest request) {
    return new ErasureResponse(
        request.id(),
        request.personKind(),
        request.requestedBy(),
        request.requestedAt(),
        request.dueAt(),
        request.completedAt(),
        request.results().stream()
            .map(result ->
                new ErasureResponse.Store(
                    result.store(), result.erased(), result.isClean(), result.checkedAt()))
            .toList());
  }
}
