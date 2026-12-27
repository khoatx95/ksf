package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.response.DataAccessResponse;
import com.kbi.etl.adapter.in.web.dto.response.ShareResponse;
import com.kbi.etl.application.model.result.DataAccess;
import com.kbi.etl.application.model.result.ShareState;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.time.LocalDate;

/** Shows shares and their use as the API does. */
public final class ShareWebMapper {

  private ShareWebMapper() {}

  /** One share as it is today. */
  public static ShareResponse toResponse(ShareState state, LocalDate today) {
    Share share = state.share();
    return new ShareResponse(
        share.name(),
        share.recipient(),
        share.datasets().stream().map(DatasetName::value).sorted().toList(),
        share.purpose(),
        share.owner(),
        share.startsOn(),
        share.endsOn(),
        state.isActive(today),
        state.revokedAt());
  }

  /** One minute of a dataset. */
  public static DataAccessResponse toResponse(DataAccess access) {
    return new DataAccessResponse(
        access.dataset().value(), access.minute(), access.requests(), access.records());
  }
}
