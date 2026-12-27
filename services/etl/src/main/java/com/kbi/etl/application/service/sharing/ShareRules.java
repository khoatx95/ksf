package com.kbi.etl.application.service.sharing;

import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.util.List;

/** What a share must not contain (PRD-026 FR-006). */
public final class ShareRules {

  private ShareRules() {}

  /** Refuses a share with a dataset that is not published or has a restricted column. */
  public static void check(Share share, List<PublishedDataset> published) {
    for (DatasetName name : share.datasets()) {
      PublishedDataset dataset =
          published.stream()
              .filter(known -> known.name().equals(name))
              .findFirst()
              .orElseThrow(() -> refused(share, name, "is not published"));
      if (dataset.columns().stream().anyMatch(PublishedColumn::isRestricted)) {
        throw refused(share, name, "has a restricted column");
      }
    }
  }

  private static IllegalArgumentException refused(Share share, DatasetName name, String reason) {
    return new IllegalArgumentException(
        "Share " + share.name() + ": the dataset " + name.value() + " " + reason);
  }
}
