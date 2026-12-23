package com.kbi.factory.adapter.out.validation;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** The JSON Schemas that ship with the service; nothing is fetched at runtime. */
final class ClasspathSchemas {

  private ClasspathSchemas() {}

  static String read(String name) {
    try (InputStream stream = ClasspathSchemas.class.getResourceAsStream("/schemas/" + name)) {
      if (stream == null) {
        throw new IllegalStateException("Missing schema " + name);
      }
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
