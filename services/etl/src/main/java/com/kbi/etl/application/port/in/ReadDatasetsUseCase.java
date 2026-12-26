package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.DataClient;
import com.kbi.etl.application.model.query.DatasetQuery;
import com.kbi.etl.application.model.result.DatasetPage;
import com.kbi.etl.application.model.result.PublishedDataset;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Reads what is published, as far as the scopes of the client go. */
public interface ReadDatasetsUseCase {

  /** The datasets that the client may read, with the columns that it may see, by name. */
  List<PublishedDataset> visible(DataClient client);

  /** When the data was last refreshed; empty when nothing is published yet. */
  Optional<Instant> refreshedAt(PublishedDataset dataset);

  /** One page of rows; a dataset outside of the scopes is not found, as one that never was. */
  DatasetPage read(DataClient client, DatasetQuery query);
}
