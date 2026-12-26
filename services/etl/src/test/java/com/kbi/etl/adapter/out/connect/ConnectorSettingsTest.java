package com.kbi.etl.adapter.out.connect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.CapturedData;
import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConnectorSettingsTest {

  private static Source source(SourceType type, String endpoint, String credential) {
    SourceDefinition definition =
        new SourceDefinition(
            type,
            URI.create(endpoint),
            new DatasetName("customers"),
            null,
            "team@example.com",
            null,
            Classification.INTERNAL,
            new SecretReference(credential),
            Map.of("region", "eu-central-1"),
            true);
    return new Source(new SourceName("shop-db"), 1, definition, Instant.EPOCH, "admin");
  }

  private static Capture tables(SourceType type) {
    return new Capture(
        new SourceName("shop-db"),
        type,
        List.of(
            new CapturedData(
                "public.customers",
                new DatasetName("customers"),
                Map.of(
                    "id", Classification.INTERNAL,
                    "email", Classification.RESTRICTED,
                    "ssn", Classification.RESTRICTED),
                Set.of("email")),
            new CapturedData(
                "public.orders",
                new DatasetName("orders"),
                Map.of("id", Classification.INTERNAL),
                Set.of())));
  }

  private static Capture topic(SourceType type, String... names) {
    return new Capture(
        new SourceName("shop-db"),
        type,
        Arrays.stream(names)
            .map(name -> new CapturedData(name, new DatasetName("orders"), Map.of(), Set.of()))
            .toList());
  }

  @Test
  void readsOnlyTheListedColumnsOfPostgres() {
    Map<String, String> settings =
        ConnectorSettings.of(
            source(SourceType.POSTGRESQL, "postgresql+tls://db:6432/shop", "etl/captures/shop-db"),
            tables(SourceType.POSTGRESQL));

    assertThat(settings)
        .containsEntry("database.hostname", "db")
        .containsEntry("database.port", "6432")
        .containsEntry("database.dbname", "shop")
        .containsEntry("database.sslmode", "verify-full")
        .containsEntry("database.password", "${vault:etl/captures/shop-db:password}")
        .containsEntry("table.include.list", "public[.]customers,public[.]orders")
        .containsEntry(
            "column.include.list", "public[.]customers[.](email|id),public[.]orders[.](id)")
        .containsEntry("column.mask.with.3.chars", "public[.]customers[.](email)")
        .containsEntry("slot.name", "etl_shop_db")
        .containsEntry("publication.autocreate.mode", "disabled")
        .containsEntry("exactly.once.support", "required")
        .containsEntry(
            "transforms.raw.topics",
            "capture.shop-db.public.customers=etl.raw-customers.v1,"
                + "capture.shop-db.public.orders=etl.raw-orders.v1");
  }

  @Test
  void readsMysqlWithSchemaHistoryAndTls() {
    assertThat(
            ConnectorSettings.of(
                source(SourceType.MYSQL, "mysql+tls://db/shop", "etl/captures/shop-db"),
                tables(SourceType.MYSQL)))
        .containsEntry("connector.class", "io.debezium.connector.mysql.MySqlConnector")
        .containsEntry("database.port", "3306")
        .containsEntry("database.include.list", "shop")
        .containsEntry("database.ssl.mode", "verify_identity")
        .containsEntry("schema.history.internal.kafka.topic", "etl.capture-shop-db.schema")
        .containsKey("database.server.id")
        .doesNotContainKey("slot.name");
  }

  @Test
  void mirrorsOnlyListedTopicsAndWritesNothingToThePartner() {
    assertThat(
            ConnectorSettings.of(
                source(SourceType.PARTNER_KAFKA, "kafka+tls://p", "etl/captures/acme"),
                topic(SourceType.PARTNER_KAFKA, "acme.orders", "acme.returns")))
        .containsEntry("topics", "acme[.]orders,acme[.]returns")
        .containsEntry("source.cluster.bootstrap.servers", "p:9093")
        .containsEntry("source.cluster.security.protocol", "SASL_SSL")
        .containsEntry("emit.offset-syncs.enabled", "false")
        .containsEntry("sync.topic.acls.enabled", "false");
  }

  @Test
  void readsOneStream() {
    Source partner =
        source(SourceType.KINESIS, "https://kinesis.example.com", "etl/captures/market");
    assertThat(ConnectorSettings.of(partner, topic(SourceType.KINESIS, "ticks")))
        .containsEntry("camel.kamelet.aws-kinesis-source.stream", "ticks")
        .containsEntry("camel.kamelet.aws-kinesis-source.region", "eu-central-1")
        .containsEntry("transforms.raw.topics", "ticks=etl.raw-orders.v1");
    Capture two = topic(SourceType.KINESIS, "ticks", "trades");
    assertThatThrownBy(() -> ConnectorSettings.of(partner, two))
        .isInstanceOf(InvalidSourceException.class);
  }

  @Test
  void refusesCredentialsThatConnectMayNotRead() {
    Source source = source(SourceType.POSTGRESQL, "postgresql+tls://db/shop", "etl/sources/shop");
    Capture capture = tables(SourceType.POSTGRESQL);
    assertThatThrownBy(() -> ConnectorSettings.of(source, capture))
        .hasMessageContaining("etl/captures/");
    Source nameless = source(SourceType.POSTGRESQL, "postgresql+tls://db", "etl/captures/shop");
    assertThatThrownBy(() -> ConnectorSettings.of(nameless, capture))
        .hasMessageContaining("names the database");
  }
}
