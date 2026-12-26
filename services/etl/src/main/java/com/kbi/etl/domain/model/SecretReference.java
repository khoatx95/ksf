package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.util.regex.Pattern;

/** Where Vault keeps a credential. The registry holds this path and never the value (FR-004). */
public record SecretReference(String path) {

  private static final Pattern SHAPE = Pattern.compile("etl(/[a-z0-9][a-z0-9_-]*)+");
  private static final int MAX_LENGTH = 200;

  /** Refuses anything that is not a path below {@code etl/}, such as a pasted secret. */
  public SecretReference {
    if (path.length() > MAX_LENGTH || !SHAPE.matcher(path).matches()) {
      throw new InvalidSourceException("A credential is a Vault path below etl/, never its value");
    }
  }
}
