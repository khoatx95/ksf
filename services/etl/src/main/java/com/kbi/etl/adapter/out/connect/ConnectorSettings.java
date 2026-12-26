package com.kbi.etl.adapter.out.connect;

import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.CapturedData;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceType;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The settings of the connector for a source. Everything that a rule of PRD-020 depends on is set
 * here and not in a file, so that no file can leave it out.
 */
final class ConnectorSettings {

  static final String KAFKA = "${env:ETL_CONNECT_BOOTSTRAP_SERVERS}";

  private ConnectorSettings() {}

  static Map<String, String> of(Source source, Capture capture) {
    Map<String, String> settings = new TreeMap<>();
    settings.put("name", source.name().value());
    // The connectors here read one log or stream each.
    settings.put("tasks.max", "1");
    settings.putAll(
        switch (capture.type()) {
          case POSTGRESQL -> DatabaseSettings.postgres(source, capture);
          case MYSQL -> DatabaseSettings.mysql(source, capture);
          case PARTNER_KAFKA -> PartnerSettings.kafka(source, capture);
          case KINESIS -> PartnerSettings.kinesis(source, capture);
          default -> throw new InvalidSourceException("No connector reads a source of this type");
        });
    settings.put("transforms", "raw");
    settings.put("transforms.raw.type", "com.kbi.etl.adapter.in.connect.RawEvents");
    settings.put("transforms.raw.source", source.name().value());
    settings.put(
        "transforms.raw.topics",
        joined(
            capture,
            ",",
            item -> prefix(source, capture) + item.name() + "=" + EventTopic.raw(item.dataset())));
    return settings;
  }

  /** What a connector puts before the name of a table or topic. */
  private static String prefix(Source source, Capture capture) {
    return capture.type() == SourceType.KINESIS ? "" : "capture." + source.name().value() + ".";
  }

  static String joined(Capture capture, String separator, Function<CapturedData, String> part) {
    return capture.data().stream().map(part).collect(Collectors.joining(separator));
  }

  /** The connectors read names as regular expressions. */
  static String literal(String name) {
    return name.replace(".", "[.]");
  }

  /** Kafka Connect reads the credential itself, and stores only this text. */
  static String secret(Source source, String field) {
    SecretReference credential = source.definition().credential();
    if (credential == null || !credential.path().startsWith("etl/captures/")) {
      throw new InvalidSourceException(
          "The credential of a captured source lies in Vault below etl/captures/");
    }
    return "${vault:" + credential.path() + ":" + field + "}";
  }
}
