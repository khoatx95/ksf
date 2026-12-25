package com.kbi.sandbox.domain.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** A library the project wants beyond the starter's: {@code group:artifact[:version]}. */
public record Library(String group, String artifact, @Nullable String version) {

  private static final Pattern COORDINATE =
      Pattern.compile(
          "([A-Za-z0-9_.-]+):([A-Za-z0-9_][A-Za-z0-9_.-]*)"
              + "(?::([A-Za-z0-9_][A-Za-z0-9_.+-]*))?");

  /** The library that the coordinate names; refused when it could not name one. */
  public static Library parse(String coordinate) {
    Matcher parts = COORDINATE.matcher(coordinate);
    if (!parts.matches() || !dotsSeparateNames(parts.group(1))) {
      throw new IllegalArgumentException("Not a library coordinate: " + coordinate);
    }
    return new Library(parts.group(1), parts.group(2), parts.group(3));
  }

  /**
   * A dot at either end or beside another would leave the repository path an empty or ".." part.
   */
  private static boolean dotsSeparateNames(String group) {
    return !group.startsWith(".") && !group.endsWith(".") && !group.contains("..");
  }

  /** As it was asked for. */
  public String coordinate() {
    return group + ":" + artifact + (version == null ? "" : ":" + version);
  }

  /**
   * The file of a Maven repository that shows it has the library: its description, or without a
   * version the list of the versions.
   */
  public String repositoryPath() {
    String directory = group.replace('.', '/') + "/" + artifact + "/";
    return version == null
        ? directory + "maven-metadata.xml"
        : directory + version + "/" + artifact + "-" + version + ".pom";
  }
}
