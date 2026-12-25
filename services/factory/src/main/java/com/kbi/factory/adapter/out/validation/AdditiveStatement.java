package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.adapter.out.validation.grammar.PostgreSQLLexer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.antlr.v4.runtime.Token;

/**
 * Tells whether a statement only adds to a schema (PRD-014 FR-004). What it does not know to be
 * adding counts as changing: a new kind of statement is refused rather than let through.
 */
final class AdditiveStatement {

  /** What {@code CREATE} makes anew; {@code OR REPLACE} is none of these. */
  private static final Set<String> CREATED =
      Set.of("table", "index", "unique", "sequence", "type", "view", "materialized", "schema");

  private AdditiveStatement() {}

  static boolean adds(List<Token> statement) {
    return switch (word(statement, 0)) {
      case "create" -> CREATED.contains(word(statement, 1));
      case "comment", "grant", "insert" -> true;
      case "alter" -> alteredByAdding(statement);
      default -> false;
    };
  }

  /** {@code ALTER TABLE ... ADD ..., ADD ...} and {@code ALTER TYPE ... ADD VALUE ...}. */
  private static boolean alteredByAdding(List<Token> statement) {
    String kind = word(statement, 1);
    if (!"table".equals(kind) && !"type".equals(kind)) {
      return false;
    }
    int name = 2;
    if ("if".equals(word(statement, name))) {
      name += 2;
    }
    if ("only".equals(word(statement, name))) {
      name++;
    }
    // The name may be qualified by its schema.
    int action = name + 1;
    while (".".equals(word(statement, action))) {
      action += 2;
    }
    List<List<Token>> actions =
        PostgreSqlCheck.split(
            statement.subList(Math.min(action, statement.size()), statement.size()),
            PostgreSQLLexer.COMMA);
    return !actions.isEmpty() && actions.stream().allMatch(part -> "add".equals(word(part, 0)));
  }

  private static String word(List<Token> tokens, int index) {
    return index < tokens.size() ? tokens.get(index).getText().toLowerCase(Locale.ROOT) : "";
  }
}
