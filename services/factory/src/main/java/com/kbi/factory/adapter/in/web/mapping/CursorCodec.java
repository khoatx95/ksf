package com.kbi.factory.adapter.in.web.mapping;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.Base64;
import java.util.Optional;

/** The opaque pagination cursor: the last project name of the previous page. */
public final class CursorCodec {

  private CursorCodec() {}

  /** The opaque cursor after a project name. */
  public static String encode(String name) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(name.getBytes(UTF_8));
  }

  /** The name in the cursor; empty when the text is not a cursor of this API. */
  public static Optional<String> decode(String cursor) {
    try {
      String name = new String(Base64.getUrlDecoder().decode(cursor), UTF_8);
      return name.isEmpty() || name.indexOf(0) >= 0 ? Optional.empty() : Optional.of(name);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
