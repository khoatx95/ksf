package com.kbi.etl.adapter.in.web.graphql;

import graphql.GraphQLContext;
import graphql.execution.CoercedVariables;
import graphql.language.IntValue;
import graphql.language.StringValue;
import graphql.language.Value;
import graphql.schema.Coercing;
import graphql.schema.CoercingParseLiteralException;
import graphql.schema.CoercingParseValueException;
import graphql.schema.GraphQLScalarType;
import java.util.Locale;
import java.util.Objects;
import java.util.function.UnaryOperator;

/** The types of values that GraphQL itself does not have; all of them come and go as text. */
final class DatasetScalars {

  static final GraphQLScalarType LONG =
      scalar("Long", "A whole number of up to 64 bits.", value -> value);
  static final GraphQLScalarType DATE =
      scalar("Date", "A day as ISO 8601, such as 2026-01-31.", Object::toString);
  static final GraphQLScalarType DATE_TIME =
      scalar("DateTime", "A point in time as RFC 3339, in UTC.", Object::toString);

  private DatasetScalars() {}

  private static GraphQLScalarType scalar(
      String name, String description, UnaryOperator<Object> output) {
    return GraphQLScalarType.newScalar()
        .name(name)
        .description(description)
        .coercing(new TextInput(output))
        .build();
  }

  /** Leaves it to the use case to check the text, which it does for the other API as well. */
  private record TextInput(UnaryOperator<Object> output) implements Coercing<String, Object> {

    @Override
    public Object serialize(Object value, GraphQLContext context, Locale locale) {
      return output.apply(value);
    }

    @Override
    public String parseValue(Object value, GraphQLContext context, Locale locale) {
      if (value instanceof String || value instanceof Number) {
        return value.toString();
      }
      throw new CoercingParseValueException("Neither a text nor a number");
    }

    @Override
    public String parseLiteral(
        Value<?> value, CoercedVariables variables, GraphQLContext context, Locale locale) {
      return switch (value) {
        case StringValue text -> Objects.requireNonNull(text.getValue());
        case IntValue number -> number.getValue().toString();
        default -> throw new CoercingParseLiteralException("Neither a text nor a number");
      };
    }

    @Override
    public Value<?> valueToLiteral(Object value, GraphQLContext context, Locale locale) {
      return StringValue.of(value.toString());
    }
  }
}
