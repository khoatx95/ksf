package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.domain.exception.InvalidCursorException;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Maps pages and their cursors between the API and the use cases. */
public final class PageWebMapper {

  private PageWebMapper() {}

  /** The query of a page after the cursor, when there is one. */
  public static PageQuery query(int limit, @Nullable String cursor) {
    if (cursor == null) {
      return new PageQuery(limit, null);
    }
    String after =
        CursorCodec.decode(cursor)
            .orElseThrow(
                () -> new InvalidCursorException(new IllegalArgumentException("Not a cursor")));
    return new PageQuery(limit, after);
  }

  /** The page with its items and cursor as the API shows them. */
  public static <T, R> PageResponse<R> toResponse(Page<T> page, Function<T, R> item) {
    String next = page.next();
    return new PageResponse<>(
        page.items().stream().map(item).toList(), next == null ? null : CursorCodec.encode(next));
  }
}
