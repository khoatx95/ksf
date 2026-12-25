package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.adapter.out.validation.grammar.PostgreSQLLexer;
import com.kbi.factory.adapter.out.validation.grammar.PostgreSQLParser;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.SubmissionError;
import java.util.ArrayList;
import java.util.List;
import org.antlr.v4.runtime.BailErrorStrategy;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.DefaultErrorStrategy;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.atn.PredictionMode;
import org.antlr.v4.runtime.misc.Interval;
import org.antlr.v4.runtime.misc.ParseCancellationException;
import org.jspecify.annotations.Nullable;

/**
 * Checks the syntax of migrations with a grammar derived from PostgreSQL's own. The SQL is only
 * parsed: no database sees it. Each statement is parsed by itself, so one report names every
 * statement that is wrong. What a statement refers to is not checked.
 */
final class PostgreSqlCheck {

  /** Deeper brackets than any schema needs; the parser recurses once per level. */
  private static final int MAX_BRACKET_DEPTH = 100;

  /**
   * How much of one submission's failing SQL is read again with the full prediction, whose time
   * grows steeply with the length of a statement: this much takes a few seconds at worst.
   */
  private static final int MAX_FULLY_READ = 50_000;

  private static final int MAX_MESSAGE = 200;

  List<SubmissionError> check(List<MigrationFile> migrations) {
    List<SubmissionError> errors = new ArrayList<>();
    Allowance fullReading = new Allowance(MAX_FULLY_READ);
    for (MigrationFile migration : migrations) {
      check(migration, fullReading, errors);
    }
    return errors;
  }

  private static void check(
      MigrationFile file, Allowance fullReading, List<SubmissionError> errors) {
    CharStream input = CharStreams.fromString(file.sql());
    List<SubmissionError> unreadable = new ArrayList<>();
    CommonTokenStream tokens =
        new CommonTokenStream(lexer(input, new Position(file, 1, 0), unreadable));
    tokens.fill();
    errors.addAll(unreadable);
    List<Statement> statements = statements(tokens.getTokens());
    for (Statement statement : statements) {
      statement(file, input, statement, fullReading, errors);
    }
    if (statements.isEmpty() && unreadable.isEmpty()) {
      errors.add(new SubmissionError(file.path(), "The migration has no statement"));
    }
  }

  /** Every statement of these migrations that does more than add to a schema. */
  List<SubmissionError> checkAdditive(List<MigrationFile> migrations) {
    List<SubmissionError> errors = new ArrayList<>();
    for (MigrationFile file : migrations) {
      CommonTokenStream tokens =
          new CommonTokenStream(
              lexer(
                  CharStreams.fromString(file.sql()), new Position(file, 1, 0), new ArrayList<>()));
      tokens.fill();
      List<Token> code =
          tokens.getTokens().stream()
              .filter(token -> token.getChannel() == Token.DEFAULT_CHANNEL)
              .toList();
      for (List<Token> statement : split(code, PostgreSQLLexer.SEMI)) {
        if (!AdditiveStatement.adds(statement)) {
          Token first = statement.getFirst();
          errors.add(
              new SubmissionError(
                  new Position(file, first.getLine(), first.getCharPositionInLine()).of(1, 0),
                  "A new migration of a product may only add: create, add a column or a"
                      + " constraint, comment, grant or insert"));
        }
      }
    }
    return errors;
  }

  /** The runs of tokens between separators that are outside brackets, the empty ones left out. */
  static List<List<Token>> split(List<Token> tokens, int separator) {
    List<List<Token>> parts = new ArrayList<>();
    List<Token> current = new ArrayList<>();
    int depth = 0;
    for (Token token : tokens) {
      int type = token.getType();
      if (type == Token.EOF || (type == separator && depth == 0)) {
        if (!current.isEmpty()) {
          parts.add(List.copyOf(current));
        }
        current.clear();
      } else {
        current.add(token);
        depth = Math.max(0, depth + nesting(type));
      }
    }
    if (!current.isEmpty()) {
      parts.add(List.copyOf(current));
    }
    return parts;
  }

  /** Splits at each semicolon outside brackets; comments and white space belong to no statement. */
  private static List<Statement> statements(List<Token> tokens) {
    List<Statement> statements = new ArrayList<>();
    List<Token> current = new ArrayList<>();
    int depth = 0;
    int deepest = 0;
    for (Token token : tokens) {
      int type = token.getType();
      if (type == Token.EOF || (type == PostgreSQLLexer.SEMI && depth == 0)) {
        if (!current.isEmpty()) {
          statements.add(
              new Statement(current.getFirst(), current.getLast(), deepest > MAX_BRACKET_DEPTH));
        }
        current.clear();
        depth = 0;
        deepest = 0;
      } else if (token.getChannel() == Token.DEFAULT_CHANNEL) {
        current.add(token);
        depth = Math.max(0, depth + nesting(type));
        deepest = Math.max(deepest, depth);
      }
    }
    return statements;
  }

  private static int nesting(int type) {
    return switch (type) {
      case PostgreSQLLexer.OPEN_PAREN, PostgreSQLLexer.OPEN_BRACKET -> 1;
      case PostgreSQLLexer.CLOSE_PAREN, PostgreSQLLexer.CLOSE_BRACKET -> -1;
      default -> 0;
    };
  }

  private static void statement(
      MigrationFile file,
      CharStream input,
      Statement statement,
      Allowance fullReading,
      List<SubmissionError> errors) {
    Token first = statement.first();
    Position start = new Position(file, first.getLine(), first.getCharPositionInLine());
    if (statement.tooDeep()) {
      errors.add(nestedTooDeeply(start));
      return;
    }
    String sql = input.getText(Interval.of(first.getStartIndex(), statement.last().getStopIndex()));
    List<SubmissionError> found = new ArrayList<>();
    try {
      parse(sql, start, fullReading, found);
    } catch (StackOverflowError e) {
      errors.add(nestedTooDeeply(start));
      return;
    }
    // The first error of a statement: what follows it is the parser recovering.
    found.stream().findFirst().ifPresent(errors::add);
  }

  private static void parse(
      String sql, Position start, Allowance fullReading, List<SubmissionError> errors) {
    // What the lexer cannot read was reported when the file was split.
    PostgreSQLLexer lexer = new PostgreSQLLexer(CharStreams.fromString(sql));
    lexer.removeErrorListeners();
    CommonTokenStream tokens = new CommonTokenStream(lexer);
    PostgreSQLParser parser = new PostgreSQLParser(tokens);
    parser.removeErrorListeners();
    // Only the syntax is checked: the tree of a large migration would take hundreds of megabytes.
    parser.setBuildParseTree(false);
    // The fast prediction first; only a statement it cannot read is parsed again, to name the
    // error.
    parser.getInterpreter().setPredictionMode(PredictionMode.SLL);
    parser.setErrorHandler(new BailErrorStrategy());
    try {
      parser.root();
    } catch (ParseCancellationException e) {
      tokens.seek(0);
      parser.reset();
      parser.addErrorListener(new Collector(start, errors));
      parser.setErrorHandler(new DefaultErrorStrategy());
      // The full prediction also reads the rare statement that the fast one wrongly refuses.
      parser
          .getInterpreter()
          .setPredictionMode(
              fullReading.take(sql.length()) ? PredictionMode.LL : PredictionMode.SLL);
      parser.root();
    }
  }

  private static PostgreSQLLexer lexer(
      CharStream input, Position start, List<SubmissionError> errors) {
    PostgreSQLLexer lexer = new PostgreSQLLexer(input);
    lexer.removeErrorListeners();
    lexer.addErrorListener(new Collector(start, errors));
    return lexer;
  }

  private static SubmissionError nestedTooDeeply(Position start) {
    return new SubmissionError(start.of(1, 0), "The statement is nested too deeply to check");
  }

  private record Statement(Token first, Token last, boolean tooDeep) {}

  /** A number of characters that is used up. */
  private static final class Allowance {

    private int left;

    private Allowance(int characters) {
      this.left = characters;
    }

    private boolean take(int characters) {
      boolean enough = characters <= left;
      if (enough) {
        left -= characters;
      }
      return enough;
    }
  }

  /** Where a parsed text begins within its file. */
  private record Position(MigrationFile file, int line, int column) {

    /** The location of a line and column of the parsed text, both as the parser counts them. */
    String of(int foundLine, int foundColumn) {
      int inFile = line + foundLine - 1;
      int at = (foundLine == 1 ? column + foundColumn : foundColumn) + 1;
      return file.path() + ":" + inFile + ":" + at;
    }
  }

  private static final class Collector extends BaseErrorListener {

    private final Position start;
    private final List<SubmissionError> errors;

    private Collector(Position start, List<SubmissionError> errors) {
      super();
      this.start = start;
      this.errors = errors;
    }

    @Override
    public void syntaxError(
        Recognizer<?, ?> recognizer,
        @Nullable Object offendingSymbol,
        int line,
        int charPositionInLine,
        String msg,
        @Nullable RecognitionException e) {
      // The grammar's list of expected tokens is hundreds long and helps nobody.
      int expecting = msg.indexOf(" expecting ");
      String message = expecting < 0 ? msg : msg.substring(0, expecting);
      errors.add(
          new SubmissionError(
              start.of(line, charPositionInLine),
              "Syntax error: "
                  + (message.length() > MAX_MESSAGE
                      ? message.substring(0, MAX_MESSAGE) + "..."
                      : message)));
    }
  }
}
