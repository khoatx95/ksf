package com.kbi.etl.application.model.result;

import com.kbi.etl.application.model.identity.DataClient;
import com.kbi.etl.domain.model.DatasetName;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * A table of the warehouse that clients can read.
 *
 * @param source the mart, or the gold table when {@code isGold}
 * @param key the columns that tell the rows apart and give their order
 */
public record PublishedDataset(
    DatasetName name,
    String description,
    boolean isGold,
    String source,
    List<PublishedColumn> columns,
    List<PublishedColumn> key) {

  /** Refuses a key that not every reader can see, as cursors hold its values. */
  public PublishedDataset {
    columns = List.copyOf(columns);
    key = List.copyOf(key);
    if (key.isEmpty() || !columns.containsAll(key)) {
      throw new IllegalArgumentException("The key is made of columns of " + name.value());
    }
    if (key.stream().anyMatch(PublishedColumn::isRestricted)) {
      throw new IllegalArgumentException("The key of " + name.value() + " is restricted");
    }
  }

  /** The name as a field, in camel case. */
  public String field() {
    return camel(name.value().split("-", -1));
  }

  /** As the client may see it; empty when it may not know of it. */
  public Optional<PublishedDataset> visibleTo(DataClient client) {
    if (!client.mayRead(name)) {
      return Optional.empty();
    }
    boolean isAll = client.mayReadRestricted(name);
    return Optional.of(
        new PublishedDataset(
            name,
            description,
            isGold,
            source,
            columns.stream().filter(column -> isAll || !column.isRestricted()).toList(),
            key));
  }

  static String camel(String... words) {
    return words[0]
        + Arrays.stream(words)
            .skip(1)
            .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
            .collect(Collectors.joining());
  }
}
