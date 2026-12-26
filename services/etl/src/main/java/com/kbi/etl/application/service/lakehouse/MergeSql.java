package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.EngineJob.Query;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** The SQL that brings received records into a table with one row for each key. */
final class MergeSql {

  static final LakeColumn CHANGED_AT = new LakeColumn("_changed_at", ColumnType.TIMESTAMP);
  static final LakeColumn RECEIVED_AT = new LakeColumn("_received_at", ColumnType.TIMESTAMP);
  static final LakeColumn POSITION = new LakeColumn("_position", ColumnType.BIGINT);

  private final TransformEngine engine;
  private final LakeDataset dataset;
  private final List<LakeColumn> columns;

  /** Merges records with these columns. */
  MergeSql(TransformEngine engine, LakeDataset dataset, List<LakeColumn> columns) {
    this.engine = engine;
    this.dataset = dataset;
    this.columns = columns;
  }

  private String each(Collection<String> names, String pattern, String joiner) {
    return TypedSql.each(engine, names, pattern, joiner);
  }

  /** The latest record of each key. */
  Query latest() {
    return new Query(
        "latest",
        """
        select * from (
          select t.*, row_number() over (partition by %s
            order by _changed_at desc, _received_at desc, _position desc) as _number
          from typed t where not _refused
        ) n where _number = 1
        """
            .formatted(each(dataset.key(), "%s", ", ")));
  }

  private String sameKey(String other) {
    return each(dataset.key(), "s.%s = " + other + ".%s", " and ");
  }

  /** Those that change the table: a record that it has already is not later than itself. */
  Query changes() {
    return new Query(
        "changes",
        """
        select l.* from latest l left join silver s on %s
        where (s._changed_at is null and not l._deleted)
          or (l._changed_at, l._received_at, l._position)
            > (s._changed_at, s._received_at, s._position)
        """
            .formatted(sameKey("l")));
  }

  /** The files of the table that hold a row which changes, and those given. */
  Query touched(Collection<String> also) {
    String files =
        also.stream().map(file -> "'" + file + "'").collect(Collectors.joining(", ", "(", ")"));
    return new Query(
        "touched",
        "select distinct s._file as _path from silver s left join changes c on "
            + sameKey("c")
            + " where c._changed_at is not null"
            + (also.isEmpty() ? "" : " or s._file in " + files));
  }

  /** How many rows come, go, and were refused. */
  static Query counts() {
    return new Query(
        "counts",
        """
        select (select count(*) from changes where not _deleted),
          (select count(*) from changes where _deleted),
          (select count(*) from typed where _refused)
        """);
  }

  /**
   * The rows of the files that are written anew.
   *
   * @param table all columns of the table
   * @param known the columns that it has so far, under their names
   */
  String output(List<LakeColumn> table, Set<String> known) {
    Set<String> incoming = new HashSet<>();
    columns.forEach(column -> incoming.add(column.name()));
    List.of(CHANGED_AT, RECEIVED_AT, POSITION).forEach(column -> incoming.add(column.name()));
    return "select "
        + select(table, known)
        + " from silver s where s._file in (select _path from touched)"
        + " and not exists (select 1 from changes c where "
        + sameKey("c")
        + ") union all select "
        + select(table, incoming)
        + " from changes where not _deleted";
  }

  private String select(List<LakeColumn> table, Set<String> present) {
    return table.stream()
        .map(column -> {
          String name = engine.quoted(column.name());
          return "cast(%s as %s) as %s"
              .formatted(
                  present.contains(column.name()) ? name : "null",
                  engine.type(column.type()),
                  name);
        })
        .collect(Collectors.joining(", "));
  }
}
