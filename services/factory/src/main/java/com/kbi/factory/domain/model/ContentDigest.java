package com.kbi.factory.domain.model;

import java.util.regex.Pattern;

/** The SHA-256 digest of some content, as 64 lowercase hexadecimal digits. */
public record ContentDigest(String value) {

  private static final Pattern FORM = Pattern.compile("[0-9a-f]{64}");

  /** Refuses anything but a SHA-256 digest. */
  public ContentDigest {
    if (!FORM.matcher(value).matches()) {
      throw new IllegalArgumentException("Not a SHA-256 digest");
    }
  }
}
