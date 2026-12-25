package com.kbi.factory.domain.model;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The path under which an agent reads a file of {@code main} as its run last saw it (PRD-014). */
public record MainFilePath(RunId runId, String file) {

  private static final Pattern FORM =
      Pattern.compile("main/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})/(.+)");

  /** The path. */
  public String path() {
    return "main/" + runId.value() + "/" + file;
  }

  /** The run and file the path names; empty when it names none. */
  public static Optional<MainFilePath> parse(String path) {
    Matcher matcher = FORM.matcher(path);
    return matcher.matches()
        ? Optional.of(
            new MainFilePath(new RunId(UUID.fromString(matcher.group(1))), matcher.group(2)))
        : Optional.empty();
  }
}
