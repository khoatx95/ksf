package com.kbi.factory.adapter.in.mcp;

import java.util.HashMap;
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

  /** A yes or no; no when the call leaves it out. */
  boolean flag(String name) {
    Object value = values.get(name);
    if (value == null) {
      return false;
    }
    if (value instanceof Boolean flag) {
      return flag;
    }
    throw new InvalidToolArgumentException(name + " must be true or false");
  }

  /** The argument as it came; null when the call has none of that name. */
  @Nullable Object value(String name) {
    return values.get(name);
  }

  UUID id(String name) {
    try {
      return UUID.fromString(text(name));
    } catch (IllegalArgumentException e) {
      throw new InvalidToolArgumentException(name + " must be a UUID", e);
    }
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

  Map<?, ?> object(String name) {
    if (values.get(name) instanceof Map<?, ?> object) {
      return object;
    }
    throw new InvalidToolArgumentException(name + " is required and must be an object");
  }

  List<ToolArguments> objects(String name, int max) {
    if (values.get(name) instanceof List<?> list
        && !list.isEmpty()
        && list.size() <= max
        && list.stream().allMatch(Map.class::isInstance)) {
      return list.stream()
          .map(Map.class::cast)
          .map(item -> new ToolArguments(members(item)))
          .toList();
    }
    throw new InvalidToolArgumentException(name + " must be a list of 1 to " + max + " objects");
  }

  static Map<String, Object> members(Map<?, ?> object) {
    Map<String, Object> members = new HashMap<>();
    object.forEach((key, value) -> {
      if (value != null) {
        members.put(String.valueOf(key), value);
      }
    });
    return members;
  }
}
