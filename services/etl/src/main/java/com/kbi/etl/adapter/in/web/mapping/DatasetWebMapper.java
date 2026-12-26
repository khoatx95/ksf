package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.response.DatasetPageResponse;
import com.kbi.etl.adapter.in.web.dto.response.DatasetResponse;
import com.kbi.etl.application.model.result.DatasetPage;
import com.kbi.etl.application.model.result.PublishedDataset;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Maps published datasets to the API. */
public final class DatasetWebMapper {

  private DatasetWebMapper() {}

  /** The dataset as the client may see it. */
  public static DatasetResponse toResponse(
      PublishedDataset dataset, @Nullable Instant refreshedAt) {
    return new DatasetResponse(
        dataset.name().value(),
        dataset.description(),
        refreshedAt,
        dataset.columns().stream()
            .map(column ->
                new DatasetResponse.Field(
                    column.field(), column.type().name(), column.description(), column.isFilter()))
            .toList());
  }

  /** The page with its cursor. */
  public static DatasetPageResponse toResponse(DatasetPage page) {
    String next = page.next();
    return new DatasetPageResponse(
        page.refreshedAt(), page.items(), next == null ? null : CursorCodec.encode(next));
  }
}
