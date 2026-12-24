package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.command.CodePartCommand;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.SourceFile;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The arguments of {@code submit_code}: a whole change, or one part of one. */
final class CodeArguments {

  /** The most files, deletions or libraries one call names. */
  static final int MAX_ENTRIES = 2000;

  private final ToolArguments arguments;

  CodeArguments(ToolArguments arguments) {
    this.arguments = arguments;
  }

  int baseVersion() {
    if (arguments.value("baseVersion") instanceof Integer number && number >= 0) {
      return number;
    }
    throw new InvalidToolArgumentException("baseVersion is required and must be 0 or more");
  }

  /** Whether the call carries a part; it then carries nothing of a whole change. */
  boolean isPart() {
    if (arguments.value("part") == null) {
      return false;
    }
    if (arguments.value("files") != null
        || arguments.value("deletions") != null
        || arguments.value("libraries") != null) {
      throw new InvalidToolArgumentException("Send either part or files, deletions and libraries");
    }
    return true;
  }

  CodePartCommand part() {
    ToolArguments part = new ToolArguments(ToolArguments.members(arguments.object("part")));
    return new CodePartCommand(
        part.positive("number"), part.positive("total"), part.text("digest"), part.text("data"));
  }

  CodeChange change() {
    List<String> deletions = texts("deletions");
    return new CodeChange(files(), deletions == null ? List.of() : deletions, texts("libraries"));
  }

  private List<SourceFile> files() {
    Object value = arguments.value("files");
    if (value == null || (value instanceof List<?> list && list.isEmpty())) {
      return List.of();
    }
    return arguments.objects("files", MAX_ENTRIES).stream()
        .map(file -> new SourceFile(file.text("path"), file.text("content")))
        .toList();
  }

  /** The strings; null when the argument is absent, which an empty list is not. */
  private @Nullable List<String> texts(String name) {
    Object value = arguments.value(name);
    if (value == null) {
      return null;
    }
    if (value instanceof List<?> list
        && list.size() <= MAX_ENTRIES
        && list.stream().allMatch(String.class::isInstance)) {
      return list.stream().map(String.class::cast).toList();
    }
    throw new InvalidToolArgumentException(
        name + " must be a list of at most " + MAX_ENTRIES + " strings");
  }
}
