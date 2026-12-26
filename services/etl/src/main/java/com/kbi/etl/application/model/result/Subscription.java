package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.SourceName;
import java.net.URI;

/**
 * What an MQTT client needs to receive the messages of a source. Its text form hides the password.
 *
 * @param version changes when the source or its credential does
 */
public record Subscription(
    SourceName source,
    String version,
    URI endpoint,
    String topicFilter,
    String username,
    String password) {

  @Override
  public String toString() {
    return "Subscription[source=" + source.value() + ", version=" + version + "]";
  }
}
