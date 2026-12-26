package com.kbi.etl.adapter.out.connect;

import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.Source;
import java.net.URI;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** The settings of the connectors that mirror the streams of partners. */
final class PartnerSettings {

  private PartnerSettings() {}

  static Map<String, String> kafka(Source source, Capture capture) {
    URI endpoint = Objects.requireNonNull(source.definition().endpoint());
    Map<String, String> settings = new TreeMap<>();
    settings.put("connector.class", "org.apache.kafka.connect.mirror.MirrorSourceConnector");
    settings.put("exactly.once.support", "required");
    settings.put("source.cluster.alias", "capture." + source.name().value());
    settings.put("target.cluster.alias", "etl");
    settings.put(
        "source.cluster.bootstrap.servers",
        endpoint.getHost() + ":" + (endpoint.getPort() < 0 ? 9093 : endpoint.getPort()));
    settings.put("source.cluster.security.protocol", "SASL_SSL");
    settings.put("source.cluster.sasl.mechanism", "SCRAM-SHA-512");
    settings.put(
        "source.cluster.sasl.jaas.config",
        "org.apache.kafka.common.security.scram.ScramLoginModule required username=\""
            + ConnectorSettings.secret(source, "username")
            + "\" password=\""
            + ConnectorSettings.secret(source, "password")
            + "\";");
    settings.put("source.consumer.isolation.level", "read_committed");
    settings.put("target.cluster.bootstrap.servers", ConnectorSettings.KAFKA);
    settings.put(
        "topics",
        ConnectorSettings.joined(capture, ",", item -> ConnectorSettings.literal(item.name())));
    settings.put("replication.factor", "-1");
    // Nothing is written to the partner, and none of its settings are taken over.
    settings.put("emit.offset-syncs.enabled", "false");
    settings.put("sync.topic.configs.enabled", "false");
    settings.put("sync.topic.acls.enabled", "false");
    return settings;
  }

  static Map<String, String> kinesis(Source source, Capture capture) {
    if (capture.data().size() != 1) {
      throw new InvalidSourceException("The connector reads one Kinesis stream");
    }
    String stream = capture.data().getFirst().name();
    String kamelet = "camel.kamelet.aws-kinesis-source.";
    Map<String, String> settings = new TreeMap<>();
    settings.put(
        "connector.class",
        "org.apache.camel.kafkaconnector.awskinesissource.CamelAwskinesissourceSourceConnector");
    settings.put("topics", stream);
    settings.put(kamelet + "stream", stream);
    settings.put(
        kamelet + "region",
        source
            .definition()
            .option("region")
            .orElseThrow(
                () -> new InvalidSourceException("A Kinesis source has the option region")));
    settings.put(kamelet + "accessKey", ConnectorSettings.secret(source, "access_key"));
    settings.put(kamelet + "secretKey", ConnectorSettings.secret(source, "secret_key"));
    settings.put(kamelet + "overrideEndpoint", "true");
    settings.put(
        kamelet + "uriEndpointOverride",
        Objects.requireNonNull(source.definition().endpoint()).toString());
    return settings;
  }
}
