package com.kbi.etl.application.service.serving;

import com.kbi.etl.application.model.identity.DataClient;
import com.kbi.etl.application.model.query.DatasetQuery;
import com.kbi.etl.application.model.query.RowQuery;
import com.kbi.etl.application.model.result.DatasetPage;
import com.kbi.etl.application.model.result.MartState;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.in.ReadDatasetsUseCase;
import com.kbi.etl.application.port.out.MartStore;
import com.kbi.etl.application.port.out.PublishedCatalog;
import com.kbi.etl.application.port.out.PublishedRows;
import com.kbi.etl.application.port.out.ServingMetrics;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Serves the published datasets; what a client may not read does not exist for it (FR-002). */
public final class DatasetService implements ReadDatasetsUseCase {

  private final PublishedCatalog catalog;
  private final PublishedRows rows;
  private final MartStore marts;
  private final ServingMetrics metrics;

  /** Reads with the ports. */
  public DatasetService(
      PublishedCatalog catalog, PublishedRows rows, MartStore marts, ServingMetrics metrics) {
    this.catalog = catalog;
    this.rows = rows;
    this.marts = marts;
    this.metrics = metrics;
  }

  @Override
  public List<PublishedDataset> visible(DataClient client) {
    return catalog.datasets().stream()
        .flatMap(dataset -> dataset.visibleTo(client).stream())
        .toList();
  }

  @Override
  public Optional<Instant> refreshedAt(PublishedDataset dataset) {
    return dataset.isGold()
        ? rows.loadedAt(dataset.source())
        : marts.list().stream()
            .filter(mart -> mart.name().equals(dataset.source()))
            .findFirst()
            .map(MartState::refreshedAt);
  }

  @Override
  public DatasetPage read(DataClient client, DatasetQuery query) {
    PublishedDataset dataset =
        visible(client).stream()
            .filter(known -> known.name().value().equals(query.dataset()))
            .findFirst()
            .orElseThrow(this::missing);
    // Before the rows: the time may be too early when a build ends in between, and never too late.
    Instant refreshedAt = refreshedAt(dataset).orElseThrow(this::missing);
    int limit = query.page().limit();
    String after = query.page().after();
    List<List<@Nullable Object>> found =
        rows.read(
            new RowQuery(
                dataset,
                DatasetValues.filters(dataset, query.filters()),
                after == null ? List.of() : DatasetValues.parsed(dataset, after),
                limit + 1));
    Page<Map<String, @Nullable Object>> page =
        Page.of(
            found.stream().map(row -> named(dataset, row)).toList(),
            limit,
            row -> DatasetValues.key(dataset, row));
    metrics.read(dataset.name(), client.name());
    return new DatasetPage(page.items(), refreshedAt, page.next());
  }

  private ResourceNotFoundException missing() {
    metrics.refused("not-found");
    return new ResourceNotFoundException("Dataset");
  }

  private static Map<String, @Nullable Object> named(
      PublishedDataset dataset, List<@Nullable Object> row) {
    Map<String, @Nullable Object> values = new LinkedHashMap<>();
    for (int i = 0; i < row.size(); i++) {
      values.put(dataset.columns().get(i).field(), row.get(i));
    }
    return Collections.unmodifiableMap(values);
  }
}
