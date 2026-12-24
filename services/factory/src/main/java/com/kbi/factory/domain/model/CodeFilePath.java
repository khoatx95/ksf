package com.kbi.factory.domain.model;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The path under which an agent reads a file as a code version left it (PRD-008), beside the paths
 * of {@link ProjectFilePath}.
 *
 * @param file the path within the project
 */
public record CodeFilePath(int version, String file) {

  private static final Pattern FORM = Pattern.compile("code/([1-9][0-9]{0,8})/(.+)");

  /** The path to read the file by. */
  public String path() {
    return "code/" + version + "/" + file;
  }

  /** The code version and file the path names; empty when it names none. */
  public static Optional<CodeFilePath> parse(String path) {
    Matcher matcher = FORM.matcher(path);
    return matcher.matches()
        ? Optional.of(new CodeFilePath(Integer.parseInt(matcher.group(1)), matcher.group(2)))
        : Optional.empty();
  }
}
