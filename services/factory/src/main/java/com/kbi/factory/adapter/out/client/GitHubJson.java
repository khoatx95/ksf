package com.kbi.factory.adapter.out.client;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;

/** Reads GitHub's answers, and fails on one that lacks what was asked for. */
final class GitHubJson {

  static final ParameterizedTypeReference<Map<String, Object>> OBJECT =
      new ParameterizedTypeReference<>() {};
  static final ParameterizedTypeReference<List<Map<String, Object>>> OBJECTS =
      new ParameterizedTypeReference<>() {};

  private GitHubJson() {}

  static void requireSuccess(HttpStatusCode status) {
    if (!status.is2xxSuccessful()) {
      throw new IllegalStateException("GitHub answered " + status);
    }
  }

  static <T> T required(@Nullable T body) {
    if (body == null) {
      throw new IllegalStateException("GitHub answered with no content");
    }
    return body;
  }

  static String text(Map<?, ?> object, String field) {
    if (object.get(field) instanceof String value) {
      return value;
    }
    throw new IllegalStateException("GitHub's answer has no " + field);
  }

  static Map<?, ?> object(Map<String, Object> object, String field) {
    return asObject(object.get(field));
  }

  static List<Map<?, ?>> objects(Map<String, Object> object, String field) {
    if (object.get(field) instanceof List<?> value) {
      return value.stream().<Map<?, ?>>map(GitHubJson::asObject).toList();
    }
    throw new IllegalStateException("GitHub's answer has no " + field);
  }

  private static Map<?, ?> asObject(@Nullable Object value) {
    if (value instanceof Map<?, ?> object) {
      return object;
    }
    throw new IllegalStateException("GitHub's answer is not an object");
  }
}
