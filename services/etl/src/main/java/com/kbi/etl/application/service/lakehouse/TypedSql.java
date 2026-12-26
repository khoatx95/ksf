package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.EngineJob.Query;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** The step that gives the records their types, in SQL that every engine understands. */
final class TypedSql {

  private final TransformEngine engine;
  private final LakeDataset dataset;
  private final List<LakeColumn> columns;

  /** Reads these columns from the records. */
  TypedSql(TransformEngine engine, LakeDataset dataset, List<LakeColumn> columns) {
    this.engine = engine;
    this.dataset = dataset;
    this.columns = columns;
  }

  /** The pattern with each of the names. */
  static String each(
      TransformEngine engine, Collection<String> names, String pattern, String joiner) {
    return names.stream()
        .map(name -> pattern.replace("%s", engine.quoted(name)))
        .collect(Collectors.joining(joiner));
  }

  /** A whole number may be written with a fraction of zero. */
  private String typed(LakeColumn column, String text) {
    String type = engine.type(column.type());
    return column.type().equals(ColumnType.BIGINT)
        ? "try_cast(try_cast(" + text + " as decimal(38, 9)) as " + type + ")"
        : "try_cast(" + text + " as " + type + ")";
  }

  /** The records with their types; {@code _refused} tells of a value that does not fit its type. */
  Query typed() {
    StringBuilder texts = new StringBuilder();
    StringBuilder values = new StringBuilder();
    StringBuilder refused = new StringBuilder(each(engine, dataset.key(), "%s is null", " or "));
    for (int i = 0; i < columns.size(); i++) {
      LakeColumn column = columns.get(i);
      String text = "_text" + i;
      texts
          .append(", ")
          .append(engine.field("_document", column.name()))
          .append(" as ")
          .append(text);
      values
          .append(", ")
          .append(typed(column, text))
          .append(" as ")
          .append(engine.quoted(column.name()));
      refused
          .append(" or (")
          .append(text)
          .append(" is not null and ")
          .append(engine.quoted(column.name()))
          .append(" is null)");
    }
    String latest = dataset.latestBy();
    return new Query(
        "typed",
        """
        select v.*, coalesce(%s_changed, _received_at) as _changed_at, (%s) as _refused
        from (
          select _received_at, _position, _changed, _deleted%s, %s
          from (
            select received_at as _received_at, position as _position, changed_at as _changed,
              coalesce(operation = 'DELETE', false) as _deleted%s
            from (select b.*, coalesce(document, payload) as _document from bronze b
              where violation is null) d
          ) t
        ) v
        """
            .formatted(
                latest == null ? "" : engine.quoted(latest) + ", ",
                refused,
                textNames(),
                values.substring(2),
                texts));
  }

  private String textNames() {
    StringBuilder names = new StringBuilder();
    for (int i = 0; i < columns.size(); i++) {
      names.append(", _text").append(i);
    }
    return names.toString();
  }
}
