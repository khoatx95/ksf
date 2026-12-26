package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.response.TableInputResponse;
import com.kbi.etl.adapter.in.web.dto.response.TableResponse;
import com.kbi.etl.adapter.in.web.dto.response.TableVersionResponse;
import com.kbi.etl.application.model.result.TableDetails;
import com.kbi.etl.application.model.result.TableInput;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.model.result.TableVersion;
import com.kbi.etl.domain.exception.InvalidCursorException;
import com.kbi.etl.domain.model.Layer;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** Shows the tables of the lake as the API does. */
public final class TableWebMapper {

  private TableWebMapper() {}

  /** The layer that a path names. */
  public static Layer layer(String path) {
    return Layer.valueOf(path.toUpperCase(Locale.ROOT));
  }

  /** The version that the last page ended with. */
  public static @Nullable Long before(@Nullable String after) {
    try {
      return after == null ? null : Long.valueOf(after);
    } catch (NumberFormatException e) {
      throw new InvalidCursorException(e);
    }
  }

  /** One table. */
  public static TableResponse toResponse(TableDetails details) {
    TableSnapshot table = details.snapshot();
    return new TableResponse(
        table.table().layer().folder(),
        table.table().name(),
        details.owner(),
        details.description(),
        table.version(),
        table.changedAt(),
        table.records(),
        table.columns().stream()
            .map(column -> new TableResponse.Column(column.name(), column.type().name()))
            .toList());
  }

  /** One input. */
  public static TableInputResponse toResponse(TableInput input) {
    return input.isRun()
        ? new TableInputResponse(
            "RUN", input.origin(), input.value(), input.part(), null, null, null)
        : new TableInputResponse(
            "TOPIC",
            null,
            null,
            null,
            input.origin(),
            Integer.valueOf(input.part()),
            input.value());
  }

  /** One version. */
  public static TableVersionResponse toResponse(TableVersion version) {
    return new TableVersionResponse(version.version(), version.changedAt(), version.operation());
  }
}
