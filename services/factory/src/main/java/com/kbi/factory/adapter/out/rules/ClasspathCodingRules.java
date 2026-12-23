package com.kbi.factory.adapter.out.rules;

import com.kbi.factory.application.port.out.CodingRules;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** The coding rules shipped with the factory. */
public final class ClasspathCodingRules implements CodingRules {

  private static final String RESOURCE = "/agent/coding-rules.md";

  private final String markdown = load();

  @Override
  public String markdown() {
    return markdown;
  }

  private static String load() {
    try (InputStream source =
        Objects.requireNonNull(ClasspathCodingRules.class.getResourceAsStream(RESOURCE))) {
      return new String(source.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
