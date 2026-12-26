package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.model.result.TableVersion;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.TableName;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The tables of the lake with their versions. */
public interface LakeTables {

  /** The latest version. */
  Optional<TableSnapshot> find(TableName table);

  /** An earlier version, as long as it is kept. */
  Optional<TableSnapshot> find(TableName table, long version);

  /** The versions below {@code before}, the latest first. */
  List<TableVersion> versions(TableName table, int limit, @Nullable Long before);

  /** The files of the snapshot that came after the version; all when that is not known any more. */
  List<DataFile> addedAfter(TableSnapshot snapshot, long version);

  /**
   * Adds a version after {@code base}, or the first one. Readers see all of it or nothing.
   *
   * @return false when somebody else was first, and nothing was changed
   */
  boolean commit(TableName table, @Nullable TableSnapshot base, TableChange change);

  /**
   * Adds a version with other files in place of some, which have the same rows except those that
   * were erased. Who reads only what is new does not get them once more.
   *
   * @return false when somebody else was first, and nothing was changed
   */
  boolean replace(TableSnapshot base, Map<DataFile, List<DataFile>> files);

  /** Removes versions that were replaced before the time, and files that no version needs. */
  void tidy(TableName table, Instant before);

  /** The names of the tables of a layer, in order. */
  List<TableName> list(Layer layer);
}
