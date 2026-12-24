package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.application.port.out.CodeDocumentReader;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.SourceFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the JSON document of a change sent in parts: {@code files} of {@code path} and {@code
 * content}, {@code deletions} and {@code libraries}. Anything else refuses the document.
 */
public final class JsonCodeDocumentReader implements CodeDocumentReader {

  private static final Set<String> FIELDS = Set.of("files", "deletions", "libraries");
  private static final Set<String> FILE_FIELDS = Set.of("path", "content");

  private final JsonMapper mapper =
      JsonMapper.builder()
          .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .build();

  @Override
  public Optional<CodeChange> read(String document) {
    try {
      return change(mapper.readTree(document));
    } catch (JacksonException e) {
      return Optional.empty();
    }
  }

  private static Optional<CodeChange> change(JsonNode root) {
    if (!root.isObject() || !FIELDS.containsAll(root.propertyNames())) {
      return Optional.empty();
    }
    List<SourceFile> files = files(root.get("files"));
    List<String> deletions = texts(root.get("deletions"));
    JsonNode wanted = root.get("libraries");
    List<String> libraries = texts(wanted);
    if (files == null || deletions == null || libraries == null) {
      return Optional.empty();
    }
    return Optional.of(
        new CodeChange(files, deletions, wanted == null || wanted.isNull() ? null : libraries));
  }

  /** The files of the array; empty without one, null when it is something else. */
  private static @Nullable List<SourceFile> files(@Nullable JsonNode array) {
    if (array == null || array.isNull()) {
      return List.of();
    }
    if (!array.isArray()) {
      return null;
    }
    List<SourceFile> files = new ArrayList<>();
    for (JsonNode item : array) {
      SourceFile file = file(item);
      if (file == null) {
        return null;
      }
      files.add(file);
    }
    return files;
  }

  private static @Nullable SourceFile file(JsonNode item) {
    if (!item.isObject() || !FILE_FIELDS.containsAll(item.propertyNames())) {
      return null;
    }
    JsonNode path = item.get("path");
    JsonNode content = item.get("content");
    return path != null && path.isString() && content != null && content.isString()
        ? new SourceFile(path.stringValue(), content.stringValue())
        : null;
  }

  /** The strings of the array; empty without one, null when it is something else. */
  private static @Nullable List<String> texts(@Nullable JsonNode array) {
    if (array == null || array.isNull()) {
      return List.of();
    }
    if (!array.isArray()) {
      return null;
    }
    List<String> texts = new ArrayList<>();
    for (JsonNode text : array) {
      if (!text.isString()) {
        return null;
      }
      texts.add(text.stringValue());
    }
    return texts;
  }
}
