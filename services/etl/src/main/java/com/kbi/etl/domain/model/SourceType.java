package com.kbi.etl.domain.model;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** What kind of system a source is, and how the service reaches it. */
public enum SourceType {
  REST_API("https"),
  GRAPHQL_API("https"),
  WEBHOOK(null),
  CLICKSTREAM(null),
  MQTT("mqtts"),
  POSTGRESQL("postgresql+tls"),
  MYSQL("mysql+tls"),
  PARTNER_KAFKA("kafka+tls"),
  KINESIS("https");

  private final @Nullable String scheme;

  SourceType(@Nullable String scheme) {
    this.scheme = scheme;
  }

  /** The scheme of its endpoint, always over TLS; empty when the source calls this service. */
  public Optional<String> scheme() {
    return Optional.ofNullable(scheme);
  }

  /** Whether a scheduled job reads it. */
  public boolean isPulled() {
    return this == REST_API || this == GRAPHQL_API;
  }
}
