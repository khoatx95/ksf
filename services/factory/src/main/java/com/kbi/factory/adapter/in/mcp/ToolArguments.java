package com.kbi.factory.adapter.in.mcp;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The arguments of one tool call, checked as they are read. */
final class ToolArguments {

  private final Map<String, Object> values;

  ToolArguments(@Nullable Map<String, Object> values) {
    this.values = values == null ? Map.of() : values;
  }

  String text(String name) {
    if (values.get(name) instanceof String text) {
      return text;
    }
    throw new InvalidToolArgumentException(name + " is required and must be a string");
  }

  int positive(String name) {
    if (values.get(name) instanceof Integer number && number > 0) {
      return number;
    }
    throw new InvalidToolArgumentException(name + " is required and must be a positive integer");
  }

  UUID id(String name) {
    return parse(name, text(name));
  }

  @Nullable UUID optionalId(String name) {
    return values.get(name) == null ? null : id(name);
  }

  List<String> texts(String name, int max) {
    if (values.get(name) instanceof List<?> list
        && !list.isEmpty()
        && list.size() <= max
        && list.stream().allMatch(String.class::isInstance)) {
      return list.stream().map(String.class::cast).toList();
    }
    throw new InvalidToolArgumentException(name + " must be a list of 1 to " + max + " strings");
  }

  private static UUID parse(String name, String value) {
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException e) {
      throw new InvalidToolArgumentException(name + " must be a UUID", e);
    }
  }
}
