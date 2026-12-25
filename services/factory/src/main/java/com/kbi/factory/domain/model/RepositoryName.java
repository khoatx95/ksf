package com.kbi.factory.domain.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A repository on the Git host, as {@code owner/name}. */
public record RepositoryName(String owner, String name) {

  private static final Pattern FORM =
      Pattern.compile("([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9._-]{1,100})");

  /** Refuses names the Git host would not take, or that would change the path of a request. */
  public RepositoryName {
    if (!FORM.matcher(owner + "/" + name).matches() || ".".equals(name) || "..".equals(name)) {
      throw new IllegalArgumentException("Name a repository as owner/name");
    }
  }

  /** The repository that the text names. */
  public static RepositoryName parse(String full) {
    Matcher matcher = FORM.matcher(full);
    if (!matcher.matches()) {
      throw new IllegalArgumentException("Name a repository as owner/name");
    }
    return new RepositoryName(matcher.group(1), matcher.group(2));
  }

  /** The repository as {@code owner/name}. */
  public String full() {
    return owner + "/" + name;
  }
}
